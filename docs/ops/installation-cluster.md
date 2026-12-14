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

## 2. Ajout d'un agent
À compléter (`infra/scripts/join-agent.sh`) quand k3s-2 et k3s-3 seront prêtes.

## 3. À ne jamais versionner
Jeton `node-token`, kubeconfig `k3s.yaml`, clés d'authentification Tailscale.
