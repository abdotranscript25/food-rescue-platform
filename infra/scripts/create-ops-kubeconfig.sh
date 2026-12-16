#!/usr/bin/env bash
# Génère le kubeconfig d'un membre OPS limité au namespace foodrescue-app (SCRUM-72)
# Usage (sur k3s-1, avec kubectl administrateur) : ./create-ops-kubeconfig.sh <compte> [durée]
#   ex. : ./create-ops-kubeconfig.sh ops-hiba 720h
# Prérequis : kubectl apply -f deploy/k8s/security/rbac/ops-foodrescue-app.yaml
# Le fichier produit contient un jeton : il est créé en mode 600 dans ~/acces-ops/, HORS du dépôt Git,
# et se transmet uniquement en privé. Le jeton expire après la durée demandée (720h = 30 jours par défaut) :
# relancer simplement le script pour le renouveler.
set -euo pipefail

if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
  echo "Usage : $0 <compte> [durée, ex. 720h]"
  exit 1
fi

COMPTE="$1"
DUREE="${2:-720h}"
NS_COMPTES="foodrescue-access"
NS_CIBLE="foodrescue-app"
DOSSIER="${HOME}/acces-ops"
FICHIER="${DOSSIER}/kubeconfig-${COMPTE}.yaml"

# Adresse de l'API joignable depuis les autres VM : l'IP Tailscale de k3s-1 (incluse dans le certificat via tls-san)
SERVER_IP="$(tailscale ip -4 2>/dev/null | head -n1 || true)"
if [ -z "$SERVER_IP" ]; then
  echo "Erreur : IP Tailscale introuvable. Vérifier que Tailscale est connecté (tailscale status)."
  exit 1
fi

if ! kubectl -n "$NS_COMPTES" get serviceaccount "$COMPTE" >/dev/null 2>&1; then
  echo "Erreur : compte $COMPTE absent de $NS_COMPTES."
  echo "Appliquer d'abord deploy/k8s/security/rbac/ops-foodrescue-app.yaml"
  exit 1
fi

# Certificat de l'autorité du cluster (public) et jeton à durée limitée du compte
CA_DATA="$(kubectl config view --raw --minify -o jsonpath='{.clusters[0].cluster.certificate-authority-data}')"
TOKEN="$(kubectl -n "$NS_COMPTES" create token "$COMPTE" --duration="$DUREE")"

umask 077
mkdir -p "$DOSSIER"
cat > "$FICHIER" <<EOF
apiVersion: v1
kind: Config
clusters:
  - name: foodrescue
    cluster:
      server: https://${SERVER_IP}:6443
      certificate-authority-data: ${CA_DATA}
users:
  - name: ${COMPTE}
    user:
      token: ${TOKEN}
contexts:
  - name: ${COMPTE}@foodrescue
    context:
      cluster: foodrescue
      user: ${COMPTE}
      namespace: ${NS_CIBLE}
current-context: ${COMPTE}@foodrescue
EOF
chmod 600 "$FICHIER"
unset TOKEN

# Vérification des droits avec le fichier produit (attendu : yes, yes, yes, no, no, puis pod privilégié refusé)
verifier() {
  local resultat
  resultat="$(kubectl --kubeconfig "$FICHIER" auth can-i "$@" 2>/dev/null || true)"
  printf '  %-55s %s\n' "$*" "${resultat:-no}"
}
echo "Droits de ${COMPTE} :"
verifier create deployments -n "$NS_CIBLE"
verifier get secrets -n "$NS_CIBLE"
verifier list nodes
verifier get pods -n foodrescue-infra
verifier get secrets -n foodrescue-infra

# Pod Security : un pod privilégié doit être refusé dans foodrescue-app (attendu : refusé)
if kubectl --kubeconfig "$FICHIER" -n "$NS_CIBLE" run test-pod-privilegie --image=busybox:1.36 --restart=Never \
     --overrides='{"spec":{"containers":[{"name":"t","image":"busybox:1.36","securityContext":{"privileged":true}}]}}' \
     --dry-run=server >/dev/null 2>&1; then
  printf '  %-55s %s\n' "pod privilégié dans $NS_CIBLE" "ACCEPTÉ (anormal : appliquer deploy/k8s/namespaces.yaml)"
else
  printf '  %-55s %s\n' "pod privilégié dans $NS_CIBLE" "refusé"
fi

echo
echo "Kubeconfig créé : ${FICHIER} (valable ${DUREE})"
echo "À transmettre EN PRIVÉ, jamais dans Git, Jira ou un groupe."
