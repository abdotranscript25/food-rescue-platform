# Installation du cluster K3s (SCRUM-72)

Cluster à 3 nœuds : `k3s-1` (server) et `k3s-2`, `k3s-3` (agents). Réseau entre nœuds : Tailscale.

## 1. Server k3s-1

### Prérequis
- VM Ubuntu Server, accès SSH.
- Tailscale installé et connecté :
  ```bash
  curl -fsSL https://tailscale.com/install.sh | sh
  sudo tailscale up --hostname=k3s-1
  tailscale ip -4
  ```
- Dépôt cloné sur la VM.

### Installation
```bash
cd food-rescue-platform
chmod +x infra/scripts/install-server.sh
./infra/scripts/install-server.sh
```
Le script lit l'IP Tailscale, génère `/etc/rancher/k3s/config.yaml` à partir de
`infra/k3s/config-server.yaml.example`, puis installe K3s.

### Vérification
```bash
sudo systemctl status k3s --no-pager
sudo k3s kubectl get nodes -o wide
sudo k3s kubectl get nodes --show-labels | grep foodrescue
sudo k3s secrets-encrypt status
```
Résultat attendu : k3s-1 visible avec l'IP Tailscale, label `foodrescue/role=infra`,
chiffrement des secrets activé. Le nœud est `NotReady` tant que Cilium n'est pas installé (SCRUM-73).

## 2. Ajout d'un agent (k3s-2, k3s-3)

Guide pas à pas pour les membres qui préparent un agent (VM, Tailscale, jonction, dépannage) :
[`guide-vm-workers.md`](guide-vm-workers.md).

### Prérequis
- VM Ubuntu Server avec accès Internet.
- La VM rejoint le **même tailnet** que k3s-1 (invitation de l'utilisateur dans la console Tailscale,
  puis `sudo tailscale up --hostname=<nom>` sur la VM). Un nœud simplement « partagé » ne suffit pas :
  les nœuds doivent pouvoir s'atteindre dans les deux sens (kubelet 10250, tunnel VXLAN de Cilium, UDP 8472).
- Si `ufw` est actif : `sudo ufw allow in on tailscale0`.
- Même version de K3s que le server.

### Sur k3s-1 : récupérer la version et le jeton
```bash
kubectl get nodes -o wide                              # colonne VERSION
sudo cat /var/lib/rancher/k3s/server/node-token        # jeton : à transmettre par un canal privé
```
Le jeton ne doit jamais être écrit dans Git, Jira ni une messagerie de groupe.

### Sur l'agent
```bash
tailscale status
tailscale ping <IP_TAILSCALE_DE_K3S_1>
chmod +x infra/scripts/join-agent.sh
./infra/scripts/join-agent.sh k3s-2 <IP_TAILSCALE_DE_K3S_1> <VERSION_K3S>
```
Le script demande le jeton à la saisie (non affiché), écrit `/etc/rancher/k3s/config.yaml` en mode 600
à partir de `infra/k3s/config-agent.yaml.example`, puis installe l'agent.

### Vérification (sur k3s-1)
```bash
kubectl get nodes -o wide
kubectl get nodes --show-labels | grep foodrescue
cilium status
```
Résultat attendu : k3s-2 et k3s-3 en `Ready` avec le label `foodrescue/role=app`, et un pod Cilium par nœud.

### Retirer un nœud
```bash
kubectl drain <noeud> --ignore-daemonsets --delete-emptydir-data   # sur k3s-1
kubectl delete node <noeud>                                        # sur k3s-1
sudo /usr/local/bin/k3s-agent-uninstall.sh                         # sur l'agent
```

## 3. À ne jamais versionner
Jeton `node-token`, kubeconfig `k3s.yaml`, clés d'authentification Tailscale.
