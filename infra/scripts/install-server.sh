#!/usr/bin/env bash
# Installation du server K3s sur k3s-1 (SCRUM-72)
# Usage : ./install-server.sh [version_k3s]
#   ex. : ./install-server.sh v1.31.4+k3s1   (sans argument : canal stable)
# Prérequis : Tailscale installé et connecté (tailscale up --hostname=k3s-1).
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
TEMPLATE="${REPO_DIR}/infra/k3s/config-server.yaml.example"
CONFIG_DIR="/etc/rancher/k3s"
K3S_VERSION="${1:-}"

command -v tailscale >/dev/null || { echo "Tailscale n'est pas installé."; exit 1; }

NODE_IP="$(tailscale ip -4 | head -n1)"
[ -n "${NODE_IP}" ] || { echo "Pas d'IP Tailscale : lancez 'sudo tailscale up --hostname=k3s-1'."; exit 1; }
echo "IP Tailscale détectée : ${NODE_IP}"

sudo mkdir -p "${CONFIG_DIR}"
sed "s/__NODE_IP__/${NODE_IP}/g" "${TEMPLATE}" | sudo tee "${CONFIG_DIR}/config.yaml" >/dev/null
sudo chmod 600 "${CONFIG_DIR}/config.yaml"

# Avant K3s/Cilium : empêche Tailscale d'utiliser le réseau des pods (boucle Tailscale <-> Cilium)
"${REPO_DIR}/infra/scripts/install-garde-tailscale.sh"

if [ -n "${K3S_VERSION}" ]; then
  curl -sfL https://get.k3s.io | INSTALL_K3S_VERSION="${K3S_VERSION}" sh -s - server
else
  curl -sfL https://get.k3s.io | sh -s - server
fi

echo
echo "K3s installé. Le nœud reste NotReady tant que Cilium n'est pas installé (SCRUM-73)."
echo "Vérification : sudo k3s kubectl get nodes -o wide"
echo "Le jeton des agents est dans /var/lib/rancher/k3s/server/node-token : ne jamais le versionner."
