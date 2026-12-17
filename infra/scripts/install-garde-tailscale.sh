#!/usr/bin/env bash
# Installe et active la règle qui empêche Tailscale de passer par le réseau des pods (SCRUM-72).
# À lancer sur chaque nœud (k3s-1, k3s-2, k3s-3). Sans effet si la règle est déjà en place.
# Détails : infra/tailscale/tailscale-pas-via-pods.service
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
UNIT="tailscale-pas-via-pods.service"

sudo install -m 0644 "${REPO_DIR}/infra/tailscale/${UNIT}" "/etc/systemd/system/${UNIT}"
sudo systemctl daemon-reload
sudo systemctl enable --now "${UNIT}"

if sudo iptables -C OUTPUT -d 10.42.0.0/16 -p udp -m mark --mark 0x80000/0xff0000 \
     -m comment --comment tailscale-pas-via-reseau-pods -j DROP 2>/dev/null; then
  echo "Règle active : Tailscale ne peut plus utiliser le réseau des pods (10.42.0.0/16)."
else
  echo "Règle absente : vérifiez « systemctl status ${UNIT} »." >&2
  exit 1
fi
