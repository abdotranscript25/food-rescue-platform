#!/usr/bin/env bash
# Crée les Secrets de PostgreSQL et RabbitMQ dans foodrescue-infra (SCRUM-62)
# Usage : ./create-infra-secrets.sh        (sur k3s-1, kubectl configuré)
# Les mots de passe sont générés aléatoirement et ne sont ni affichés ni écrits dans un fichier.
# Si un Secret existe déjà, il n'est PAS modifié (changer un mot de passe après l'initialisation de la base
# ne change pas le mot de passe déjà enregistré dans PostgreSQL).
set -euo pipefail

NS="foodrescue-infra"
command -v openssl >/dev/null || { echo "openssl est requis."; exit 1; }
kubectl get namespace "${NS}" >/dev/null 2>&1 || { echo "Namespace ${NS} absent : appliquez d'abord deploy/k8s/namespaces.yaml."; exit 1; }

gen() { openssl rand -base64 32 | tr -d '/+=\n' | cut -c1-24; }

if kubectl -n "${NS}" get secret postgres-credentials >/dev/null 2>&1; then
  echo "postgres-credentials existe déjà : inchangé."
else
  kubectl -n "${NS}" create secret generic postgres-credentials --from-env-file=<(
    printf 'POSTGRES_PASSWORD=%s\n' "$(gen)"
    for svc in OFFERS RESERVATIONS AUTH USERS PRODUCTS PAYMENTS DELIVERIES; do
      printf 'PASSWORD_%s=%s\n' "${svc}" "$(gen)"
    done
  )
fi

if kubectl -n "${NS}" get secret rabbitmq-credentials >/dev/null 2>&1; then
  echo "rabbitmq-credentials existe déjà : inchangé."
else
  kubectl -n "${NS}" create secret generic rabbitmq-credentials --from-env-file=<(
    printf 'RABBITMQ_DEFAULT_USER=%s\n' "foodrescue"
    printf 'RABBITMQ_DEFAULT_PASS=%s\n' "$(gen)"
  )
fi

echo
kubectl -n "${NS}" get secrets
