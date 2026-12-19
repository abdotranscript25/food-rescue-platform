#!/usr/bin/env bash
# Installe les gardes Tailscale <-> Cilium d'un nœud (SCRUM-72).
# À lancer sur chaque nœud (k3s-1, k3s-2, k3s-3). Sans effet si tout est déjà en place.
#  1. Tailscale ne passe pas par le réseau des pods (boucle avec le tunnel Cilium) :
#     infra/tailscale/tailscale-pas-via-pods.service
#  2. src_valid_mark reste à 0, sinon les proxys L7 de Cilium (DNS, Envoy) ne reçoivent rien :
#     infra/tailscale/tailscaled-sans-src-valid-mark.conf et infra/tailscale/90-foodrescue-src-valid-mark.conf
# Tailscale n'est pas redémarré : la connexion du nœud au cluster n'est pas coupée.
set -euo pipefail

REPO_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
UNIT="tailscale-pas-via-pods.service"
DROPIN_DIR="/etc/systemd/system/tailscaled.service.d"
DROPIN="tailscaled-sans-src-valid-mark.conf"
SYSCTL_FILE="90-foodrescue-src-valid-mark.conf"
erreurs=0

# --- 1. Boucle Tailscale <-> Cilium
sudo install -m 0644 "${REPO_DIR}/infra/tailscale/${UNIT}" "/etc/systemd/system/${UNIT}"

# --- 2. src_valid_mark : tailscaled ne l'active plus à son démarrage, et il est remis à 0 tout de suite
sudo install -d -m 0755 "${DROPIN_DIR}"
sudo install -m 0644 "${REPO_DIR}/infra/tailscale/${DROPIN}" "${DROPIN_DIR}/${DROPIN}"
sudo install -m 0644 "${REPO_DIR}/infra/tailscale/${SYSCTL_FILE}" "/etc/sysctl.d/${SYSCTL_FILE}"
sudo systemctl daemon-reload
sudo systemctl enable --now "${UNIT}"
# tailscaled n'écrit ce réglage qu'à son démarrage : le remettre à 0 suffit, sans le redémarrer.
sudo sysctl -q -w net.ipv4.conf.all.src_valid_mark=0

# --- Vérifications
if sudo iptables -C OUTPUT -d 10.42.0.0/16 -p udp -m mark --mark 0x80000/0xff0000 \
     -m comment --comment tailscale-pas-via-reseau-pods -j DROP 2>/dev/null; then
  echo "OK  : Tailscale ne peut plus utiliser le réseau des pods (10.42.0.0/16)."
else
  echo "ERREUR : règle absente, vérifiez « systemctl status ${UNIT} »." >&2
  erreurs=1
fi

if [ "$(sysctl -n net.ipv4.conf.all.src_valid_mark)" = "0" ]; then
  echo "OK  : net.ipv4.conf.all.src_valid_mark = 0 (proxys L7 de Cilium joignables)."
else
  echo "ERREUR : net.ipv4.conf.all.src_valid_mark n'est pas à 0." >&2
  erreurs=1
fi

if systemctl show tailscaled --property=Environment | grep -q 'TS_DEBUG_DISABLE_SRC_VALID_MARK=true'; then
  echo "OK  : tailscaled démarrera avec TS_DEBUG_DISABLE_SRC_VALID_MARK=true."
else
  echo "ERREUR : complément systemd de tailscaled non pris en compte (${DROPIN_DIR}/${DROPIN})." >&2
  erreurs=1
fi

TAILSCALED="$(command -v tailscaled || echo /usr/sbin/tailscaled)"
if ! grep -aqF 'TS_DEBUG_DISABLE_SRC_VALID_MARK' "${TAILSCALED}" 2>/dev/null; then
  echo "ATTENTION : cette version de tailscaled ne connaît pas TS_DEBUG_DISABLE_SRC_VALID_MARK." >&2
  echo "            Elle remettra src_valid_mark à 1 à son prochain démarrage : mettre Tailscale à jour." >&2
  erreurs=1
fi

# Le contournement retiré à Tailscale ne sert qu'avec rp_filter=1 (strict) : le signaler si c'est le cas.
for i in all tailscale0; do
  if [ "$(sysctl -n "net.ipv4.conf.${i}.rp_filter" 2>/dev/null || echo 0)" = "1" ]; then
    echo "ATTENTION : net.ipv4.conf.${i}.rp_filter = 1 (strict) : le trafic Tailscale peut être rejeté." >&2
    erreurs=1
  fi
done

exit "${erreurs}"
