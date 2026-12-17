#!/usr/bin/env bash
# Faire rejoindre un agent (k3s-2 ou k3s-3) au cluster K3s (SCRUM-72)
# Usage : ./join-agent.sh <nom_du_noeud> <ip_tailscale_du_server> <version_k3s>
#   ex. : ./join-agent.sh k3s-2 100.64.0.1 v1.37.3+k3s1
# Prérequis : Tailscale installé et connecté sur cette VM, dans le même tailnet que k3s-1.
# La version de K3s DOIT être identique à celle du server (kubectl get nodes sur k3s-1).
# Le jeton est demandé à la saisie : il n'apparaît ni dans l'historique ni dans Git.
set -euo pipefail

if [ "$#" -ne 3 ]; then
  echo "Usage : $0 <nom_du_noeud> <ip_tailscale_du_server> <version_k3s>"
  exit 1
fi

NODE_NAME="$1"
SERVER_IP="$2"
K3S_VERSION="$3"

REPO_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
TEMPLATE="${REPO_DIR}/infra/k3s/config-agent.yaml.example"
CONFIG_DIR="/etc/rancher/k3s"

command -v tailscale >/dev/null || { echo "Tailscale n'est pas installé."; exit 1; }
NODE_IP="$(tailscale ip -4 | head -n1)"
[ -n "${NODE_IP}" ] || { echo "Pas d'IP Tailscale : lancez 'sudo tailscale up --hostname=${NODE_NAME}'."; exit 1; }

echo "Nœud      : ${NODE_NAME}"
echo "IP nœud   : ${NODE_IP}"
echo "Server    : ${SERVER_IP}"
echo "Version   : ${K3S_VERSION}"

# Le server doit être joignable par le réseau Tailscale
if ! timeout 5 bash -c "</dev/tcp/${SERVER_IP}/6443" 2>/dev/null; then
  echo "Le server ${SERVER_IP}:6443 est injoignable. Vérifiez Tailscale (tailscale status, tailscale ping ${SERVER_IP})."
  exit 1
fi

read -rsp "Jeton du cluster (sudo cat /var/lib/rancher/k3s/server/node-token sur k3s-1) : " K3S_TOKEN
echo
[ -n "${K3S_TOKEN}" ] || { echo "Jeton vide."; exit 1; }

sudo mkdir -p "${CONFIG_DIR}"
# Le fichier est créé en mode 600 avant d'y écrire le jeton
sudo install -m 600 /dev/null "${CONFIG_DIR}/config.yaml"
sed -e "s|__SERVER_IP__|${SERVER_IP}|g" \
    -e "s|__NODE_NAME__|${NODE_NAME}|g" \
    -e "s|__NODE_IP__|${NODE_IP}|g" \
    -e "s|__TOKEN__|${K3S_TOKEN}|g" "${TEMPLATE}" | sudo tee "${CONFIG_DIR}/config.yaml" >/dev/null
unset K3S_TOKEN

# Avant K3s/Cilium : empêche Tailscale d'utiliser le réseau des pods (boucle Tailscale <-> Cilium)
"${REPO_DIR}/infra/scripts/install-garde-tailscale.sh"

curl -sfL https://get.k3s.io | INSTALL_K3S_VERSION="${K3S_VERSION}" sh -s - agent

echo
echo "Agent installé. Sur k3s-1, vérifiez : kubectl get nodes -o wide"
echo "Le nœud passe Ready quand le pod Cilium s'y est installé (1 à 3 minutes)."
