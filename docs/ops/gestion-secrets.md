# Gestion des secrets (SCRUM-36)

Procédure de l'équipe pour créer, transmettre, changer (rotation) et révoquer les secrets du projet.

## 1. Règles

- **Aucun secret dans Git.** Les fichiers versionnés ne contiennent que des noms de variables ou des modèles sans
  valeur (`.env.example`, `deploy/k8s/infra/secrets.example.yaml`). Gitleaks bloque une PR qui en contient un.
- **Un secret = un endroit.** `.env` en local, Secret Kubernetes sur le cluster, secret GitHub pour la CI.
- **Valeurs aléatoires**, générées sur la machine qui les utilise : `openssl rand -base64 48` (JWT) ou
  `openssl rand -base64 24` (mots de passe). Jamais de valeur choisie à la main ni réutilisée d'un autre service.
- **Jamais en clair dans un message** (WhatsApp, Discord, Jira, PR, capture d'écran). Si un secret doit être transmis,
  passer par un canal privé et le changer si le doute existe.
- **Moindre privilège** : chaque service ne reçoit que les clés dont il a besoin, et chaque compte n'a que les
  droits nécessaires.
- Les Secrets du cluster sont chiffrés au repos dans la base de K3s (`secrets-encryption: true`,
  vérification : `sudo k3s secrets-encrypt status` sur k3s-1).

## 2. Inventaire

### Poste de développement (`.env`, ignoré par Git)

| Variable | Utilisée par | Création |
|---|---|---|
| `JWT_SECRET` | les 7 services JWT | chaque développeur, `openssl rand -base64 48` |
| `POSTGRES_PASSWORD` | bases PostgreSQL du Compose et services | chaque développeur, `openssl rand -base64 24` |
| `RABBITMQ_PASSWORD` | RabbitMQ du Compose et services | chaque développeur, `openssl rand -base64 24` |
| `GRAFANA_ADMIN_PASSWORD` | Grafana (`docker-compose.monitoring.yml`) | chaque développeur |
| `STRIPE_*` | payment-service | clés Stripe **de test** du compte de l'équipe |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | notification-service, reservation-service | mot de passe d'application Google |

Modèle : `.env.example`. Guide : `docs/installation-locale.md`.

### Cluster K3s

| Secret | Namespace | Contenu | Créé par |
|---|---|---|---|
| `postgres-credentials` | `foodrescue-infra` | super-utilisateur + un mot de passe par rôle `svc_*` | `infra/scripts/create-infra-secrets.sh` (OPS, k3s-1) |
| `rabbitmq-credentials` | `foodrescue-infra` | compte RabbitMQ | même script |
| `<service>-runtime` (×8) | `foodrescue-app` | clés listées dans `deploy/k8s/apps/README.md` | OPS, à la main (section 3) |
| `argocd-secret` | `argocd` | empreintes bcrypt des comptes Argo CD | `docs/ops/installation-argocd.md` |

Hors Kubernetes, sur les VM (jamais versionnés) : jeton `node-token` de K3s, `k3s.yaml`, kubeconfigs OPS
(`~/acces-ops/`), clés d'authentification Tailscale.

### CI GitHub Actions (Settings → Secrets and variables → Actions)

| Secret | Rôle | Droits |
|---|---|---|
| `DOCKER_FOOD_RESCUE_USERNAME` | compte Docker Hub | — |
| `DOCKER_FOOD_RESCUE_PASSWORD` | publication des images (push sur `main`) | jeton Docker Hub Read & Write |
| `DOCKER_FOOD_RESCUE_PULL_TOKEN` | lecture des images dans les PR | jeton Docker Hub Read-only |
| `SONAR_TOKEN` | analyse SonarCloud | jeton d'analyse du projet |
| `GITHUB_TOKEN` | fourni par GitHub à chaque job | `contents: read` par défaut |

Les PR venant d'un fork et les PR Dependabot ne reçoivent aucun de ces secrets.

## 3. Créer les Secrets `<service>-runtime`

À faire par un membre OPS ayant le droit `create secrets` dans `foodrescue-app`
(`kubectl auth can-i create secrets -n foodrescue-app`). Les valeurs sont lues sans écho et ne passent ni par
un fichier ni par l'historique du shell.

```bash
# Une seule fois : secret JWT partagé par les 7 services JWT
JWT=$(openssl rand -base64 48)

# Mot de passe du rôle PostgreSQL du service (exemple : delivery -> PASSWORD_DELIVERIES)
DB=$(kubectl -n foodrescue-infra get secret postgres-credentials -o jsonpath='{.data.PASSWORD_DELIVERIES}' | base64 -d)
MQ_USER=$(kubectl -n foodrescue-infra get secret rabbitmq-credentials -o jsonpath='{.data.RABBITMQ_DEFAULT_USER}' | base64 -d)
MQ_PASS=$(kubectl -n foodrescue-infra get secret rabbitmq-credentials -o jsonpath='{.data.RABBITMQ_DEFAULT_PASS}' | base64 -d)

kubectl -n foodrescue-app create secret generic delivery-service-runtime --from-env-file=<(
  printf 'SPRING_DATASOURCE_PASSWORD=%s\nJWT_SECRET=%s\n' "$DB" "$JWT"
  printf 'SPRING_RABBITMQ_USERNAME=%s\nSPRING_RABBITMQ_PASSWORD=%s\n' "$MQ_USER" "$MQ_PASS"
)
unset DB MQ_USER MQ_PASS
```

Répéter pour chaque ligne du tableau de `deploy/k8s/apps/README.md`, avec uniquement les clés indiquées
(par exemple pas d'AMQP pour auth-service, pas de JWT ni de DB pour notification-service). Puis `unset JWT`.
Les clés Stripe et Mail sont saisies avec `read -rs`.

Vérification (affiche les noms des clés, pas les valeurs) :
```bash
kubectl -n foodrescue-app get secrets
kubectl -n foodrescue-app describe secret delivery-service-runtime
```

> Le compte RabbitMQ est aujourd'hui partagé par les services. Un compte applicatif aux droits limités
> (vhost et permissions dédiés) est prévu, voir `deploy/k8s/apps/README.md`.

## 4. Rotation

**Quand :** immédiatement en cas de fuite ou de doute (section 5), au départ d'un membre qui y avait accès, et
au minimum avant la soutenance pour les secrets du cluster.

Principe commun : générer la nouvelle valeur, mettre à jour **toutes** ses copies, redémarrer ce qui la lit,
vérifier, puis révoquer l'ancienne.

| Secret | Procédure | Effet |
|---|---|---|
| `JWT_SECRET` (cluster) | nouvelle valeur dans les 7 `<service>-runtime` (`kubectl create secret ... --dry-run=client -o yaml \| kubectl apply -f -`), puis `kubectl -n foodrescue-app rollout restart deployment` | tous les utilisateurs sont déconnectés ; mettre à jour les 7 services **ensemble**, sinon les jetons sont refusés entre services |
| Mot de passe d'un rôle `svc_*` | 1) `ALTER ROLE svc_x PASSWORD '...'` dans PostgreSQL ; 2) même valeur dans `postgres-credentials` et dans `<service>-runtime` ; 3) redémarrer le service | changer seulement le Secret ne suffit pas : PostgreSQL garde l'ancien mot de passe (le Job d'initialisation ne recrée pas un rôle existant) |
| Super-utilisateur PostgreSQL | `ALTER ROLE postgres PASSWORD '...'` puis mise à jour de `postgres-credentials` | utilisé par le Job d'initialisation et les sauvegardes |
| RabbitMQ | `rabbitmqctl change_password <compte> '...'` dans le pod, puis `rabbitmq-credentials` et les `<service>-runtime` concernés, puis redémarrage des services | même raison : le mot de passe est enregistré dans RabbitMQ |
| Comptes Argo CD | procédure de `docs/ops/installation-argocd.md` (nouvelle empreinte bcrypt) | — |
| Kubeconfig OPS | supprimer et recréer le compte de service (`docs/ops/installation-cluster.md`) | supprimer le compte invalide tous ses jetons |
| `node-token` K3s | `sudo k3s token rotate` sur k3s-1, puis nouveau jeton dans `/etc/rancher/k3s/config.yaml` des agents | les jetons temporaires (`k3s token create`) expirent seuls après 24 h |
| Clé Tailscale | révoquer dans la console Tailscale (Settings → Keys) | les machines déjà connectées restent connectées |
| Docker Hub, `SONAR_TOKEN` | créer un nouveau jeton, le coller dans GitHub (Settings → Secrets), relancer la CI, puis supprimer l'ancien jeton | — |
| Stripe (test), Mail | regénérer dans Stripe / Google, mettre à jour `.env` et les `<service>-runtime` | — |
| Secrets locaux (`.env`) | changer la valeur puis `docker compose down -v` pour PostgreSQL, RabbitMQ et Grafana | données locales supprimées (mot de passe fixé à la création du volume) |

Après une rotation sur le cluster : `kubectl -n foodrescue-app get pods` (pas de `CrashLoopBackOff`) et
`kubectl -n foodrescue-app logs deploy/<service>` (pas d'erreur d'authentification).

## 5. En cas de fuite

1. **Prévenir l'équipe** et le responsable du secret, sans recopier la valeur.
2. **Changer ou révoquer** le secret tout de suite (section 4). Supprimer le message ou le commit ne suffit pas :
   la valeur a pu être copiée.
3. Si le secret est arrivé dans Git : le considérer comme public, faire la rotation, puis seulement nettoyer
   l'historique si l'équipe le décide.
4. Vérifier les traces d'utilisation (logs des services, connexions Argo CD, activité Docker Hub ou Stripe).
5. Noter l'incident dans le ticket Jira concerné : date, secret, action, sans la valeur.

## 6. Évolution prévue

Versionner les Secrets sous forme chiffrée (Sealed Secrets ou SOPS) pour qu'Argo CD puisse les appliquer, au lieu
de les créer à la main.
