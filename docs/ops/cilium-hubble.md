# Cilium et Hubble (SCRUM-73)

Cilium remplace Flannel (réseau des pods), kube-proxy et le contrôleur de NetworkPolicies de K3s.
Hubble donne la visibilité sur les flux. Valeurs Helm : `infra/cilium/values.yaml`.

## Prérequis
- K3s server installé avec `flannel-backend: none`, `disable-network-policy: true` et `disable-kube-proxy: true`
  (voir `infra/k3s/config-server.yaml.example` et `docs/ops/installation-cluster.md`).
- Le nœud est `NotReady` tant que Cilium n'est pas installé : c'est normal.

## Installation
```bash
mkdir -p ~/.kube
sudo cp /etc/rancher/k3s/k3s.yaml ~/.kube/config
sudo chown "$USER":"$USER" ~/.kube/config && chmod 600 ~/.kube/config
export KUBECONFIG=$HOME/.kube/config

helm repo add cilium https://helm.cilium.io/
helm repo update
helm install cilium cilium/cilium \
  --version 1.20.5 \
  --namespace kube-system \
  -f infra/cilium/values.yaml \
  --set k8sServiceHost=<IP_TAILSCALE_DE_K3S_1>
```
L'IP du server est passée en ligne de commande pour ne pas figer d'adresse dans Git.
Le fichier `~/.kube/config` ne doit jamais être versionné.

## Vérification
```bash
kubectl get nodes                 # k3s-1 passe à Ready
cilium status                     # Cilium, Operator, Envoy, Hubble Relay : OK
kubectl -n kube-system exec ds/cilium -c cilium-agent -- cilium-dbg status | grep -i -e kubeproxy -e hubble
```

## Observer les flux (Hubble)
```bash
kubectl -n kube-system port-forward svc/hubble-relay 4245:80   # laisser tourner
hubble status
hubble observe --last 20
hubble observe --verdict DROPPED
```
Interface web : `kubectl -n kube-system port-forward svc/hubble-ui 12000:80`, puis un tunnel SSH
(`ssh -L 12000:localhost:12000 <utilisateur>@<hote>`) et http://localhost:12000.

## Test de blocage
`deploy/k8s/security/network-policies/test-blocage-hubble.yaml` crée un namespace jetable `netpol-test` :
un serveur nginx, un client autorisé et un client refusé, avec une CiliumNetworkPolicy qui n'autorise
que le client `role=autorise`.
```bash
kubectl apply -f deploy/k8s/security/network-policies/test-blocage-hubble.yaml
kubectl -n netpol-test wait --for=condition=Ready pod --all --timeout=120s
kubectl -n netpol-test exec client-autorise -- curl -s -m 5 -o /dev/null -w "autorise: %{http_code}\n" http://serveur
kubectl -n netpol-test exec client-refuse   -- curl -s -m 5 -o /dev/null -w "refuse: %{http_code}\n" http://serveur
hubble observe --namespace netpol-test --verdict DROPPED --last 10
kubectl delete namespace netpol-test
```
Résultat attendu : `autorise: 200`, `refuse: 000` (délai dépassé) et des lignes `Policy denied DROPPED` dans Hubble.

## Points d'attention
- TLS de Hubble Relay désactivé pour l'instant (avertissement Helm) : à durcir.
- Le critère « les pods communiquent entre nœuds » se vérifie quand k3s-2 et k3s-3 ont rejoint le cluster.
