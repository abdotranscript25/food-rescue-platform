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

### Garde Tailscale ↔ Cilium (tous les nœuds)
`install-server.sh` et `join-agent.sh` installent le service `tailscale-pas-via-pods`
(`infra/tailscale/tailscale-pas-via-pods.service`). Il empêche Tailscale de choisir l'adresse de
`cilium_host` (réseau des pods, 10.42.0.0/16) comme chemin « direct » entre deux nœuds : ce chemin passe par le
tunnel Cilium, lui-même transporté par Tailscale, et crée une boucle (constaté sur k3s-3 : plusieurs Go envoyés,
TLS vers le kubelet en timeout). Sur un nœud installé avant ce correctif :
```bash
./infra/scripts/install-garde-tailscale.sh
tailscale status          # aucun pair en « direct 10.42.x.y »
```

### Garde src_valid_mark : proxys L7 de Cilium (tous les nœuds)
Le même script garde aussi `net.ipv4.conf.all.src_valid_mark` à 0. Tailscale le met à 1 à son démarrage
(contournement prévu pour `rp_filter=1`). Avec cette valeur, le noyau vérifie l'adresse source d'un paquet en tenant
compte de sa marque : les paquets que Cilium marque `0x200` pour ses proxys L7 passent par la table de routage 2004
(`local default`), l'adresse du pod paraît locale et le noyau les jette (raison `IP_LOCAL_SOURCE`).

Symptômes (constatés le 18/12/2026, Cilium 1.20.5) : toute règle Cilium avec proxy reste sans réponse, sans trace
dans Hubble ni dans iptables.
- DNS : `connection timed out` dans les pods des namespaces dont la règle DNS a `rules.dns` (donc aussi `toFQDNs`) ;
  Hubble montre `to-proxy FORWARDED`, puis plus rien.
- HTTP (règles L7, Envoy) : délai dépassé au lieu de `200` / `403` ; le compteur de la règle `TPROXY` augmente.

Fichiers installés par `install-garde-tailscale.sh` :
| Fichier du dépôt | Installé dans | Rôle |
|---|---|---|
| `infra/tailscale/tailscaled-sans-src-valid-mark.conf` | `/etc/systemd/system/tailscaled.service.d/` | `TS_DEBUG_DISABLE_SRC_VALID_MARK=true` : tailscaled n'écrit plus le réglage |
| `infra/tailscale/90-foodrescue-src-valid-mark.conf` | `/etc/sysctl.d/` | valeur 0 à chaque démarrage de la VM |

Tailscale n'est pas redémarré par le script (il n'écrit ce réglage qu'à son démarrage) : la connexion du nœud au
cluster n'est pas coupée. Ce contournement de Tailscale ne sert qu'avec `rp_filter=1` (strict) ; sur nos nœuds
`rp_filter` vaut 0 ou 2, le script le signale sinon.

Vérification (sur k3s-1, pour chaque nœud `<noeud>`) :
```bash
sysctl net.ipv4.conf.all.src_valid_mark                    # sur le nœud : 0
kubectl -n foodrescue-app run dns-test --rm -i --restart=Never --image=busybox:1.37 --overrides='{"spec":{"nodeSelector":{"kubernetes.io/hostname":"<noeud>"},"securityContext":{"runAsNonRoot":true,"runAsUser":65534,"seccompProfile":{"type":"RuntimeDefault"}},"containers":[{"name":"t","image":"busybox:1.37","command":["nslookup","kubernetes.default.svc.cluster.local"],"securityContext":{"allowPrivilegeEscalation":false,"capabilities":{"drop":["ALL"]}}}]}}'
# attendu : « Address: 10.43.0.1 » (le DNS de foodrescue-app passe par le proxy DNS de Cilium)
```
Diagnostic si le problème revient : `sysctl net.ipv4.conf.all.src_valid_mark` (1 = Tailscale l'a réactivé, par
exemple après une mise à jour qui ne connaît pas la variable), puis le traçage des paquets jetés pendant un test :
`echo 1 > /sys/kernel/tracing/events/skb/kfree_skb/enable` et recherche de `reason: IP_LOCAL_SOURCE` dans
`/sys/kernel/tracing/trace` (désactiver ensuite avec `echo 0`).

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

## 3. Accès kubectl de l'équipe OPS

Le kubeconfig administrateur (`/etc/rancher/k3s/k3s.yaml`) ne se transmet **jamais** : il donne tous les droits
sur tout le cluster et ne peut pas être révoqué pour une seule personne. Chaque membre OPS reçoit un accès dédié.

| Élément | Valeur |
|---|---|
| Fichier | `deploy/k8s/security/rbac/ops-foodrescue-app.yaml` |
| Comptes | `ops-hiba`, `ops-malak` (comptes de service du namespace `foodrescue-access`, où ils n'ont aucun droit) |
| Droits | rôle standard `admin` dans `foodrescue-app` uniquement ; lecture seule des nœuds, namespaces, StorageClasses, IngressClasses |
| Interdit | `foodrescue-infra` (PostgreSQL, RabbitMQ et leurs Secrets), `kube-system`, `monitoring`, modification des nœuds |
| Authentification | jeton à durée limitée (30 jours par défaut), renouvelable |
| Adresse de l'API | IP Tailscale de k3s-1, port 6443 (joignable uniquement depuis le tailnet) |

### Créer les accès (sur k3s-1)
```bash
kubectl apply -f deploy/k8s/namespaces.yaml
kubectl apply -f deploy/k8s/security/rbac/ops-foodrescue-app.yaml
chmod +x infra/scripts/create-ops-kubeconfig.sh
./infra/scripts/create-ops-kubeconfig.sh ops-hiba 720h
./infra/scripts/create-ops-kubeconfig.sh ops-malak 720h
```
Le script crée `~/acces-ops/kubeconfig-<compte>.yaml` (mode 600, hors du dépôt) et affiche les droits obtenus :
`yes` pour `create deployments` et `get secrets` dans `foodrescue-app` et pour `list nodes`, `no` dans `foodrescue-infra`.
Il vérifie enfin qu'un pod privilégié est `refusé` dans `foodrescue-app`.

**Prérequis de sécurité** : le namespace `foodrescue-app` applique le niveau Pod Security `restricted`
(`deploy/k8s/namespaces.yaml`, à appliquer avec `kubectl apply -f deploy/k8s/namespaces.yaml`). Sans lui, le rôle
`admin` permettrait de créer un pod privilégié ou avec `hostPath` sur k3s-1, d'y lire le kubeconfig administrateur
et d'obtenir tous les droits sur le cluster.

Transmettre le fichier **en privé** (par exemple `scp` vers la VM de la personne à travers Tailscale).

### Utiliser l'accès (sur la VM du membre OPS)
```bash
mkdir -p ~/.kube
mv kubeconfig-ops-hiba.yaml ~/.kube/foodrescue-app.yaml
chmod 600 ~/.kube/foodrescue-app.yaml
export KUBECONFIG=~/.kube/foodrescue-app.yaml   # à ajouter dans ~/.bashrc pour le garder
kubectl get nodes
kubectl get pods                                 # namespace foodrescue-app par défaut
```
Sur un agent K3s, `kubectl` est déjà installé (fourni par K3s).

### Renouveler, révoquer
- **Renouveler** (jeton expiré, erreur `Unauthorized`) : relancer `create-ops-kubeconfig.sh` et retransmettre le fichier.
- **Révoquer immédiatement** :
  ```bash
  kubectl -n foodrescue-app delete rolebinding ops-hiba-admin
  kubectl delete clusterrolebinding ops-hiba-lecture-cluster
  kubectl -n foodrescue-access delete serviceaccount ops-hiba
  ```
  Supprimer le compte de service invalide tous ses jetons. Retirer aussi ces objets du fichier YAML dans Git
  (sinon ils seraient recréés à la prochaine application).

## 4. À ne jamais versionner
Jeton `node-token`, kubeconfig `k3s.yaml`, kubeconfigs des membres OPS (`~/acces-ops/`), clés d'authentification Tailscale.
