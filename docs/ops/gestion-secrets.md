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
| `<service>-runtime` (×8) | `foodrescue-app` | clés listées dans `deploy/k8s/apps/README.md` | clés d'infra : OPS de k3s-1 ; clés applicatives : OPS de l'application (section 3) |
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

Chaque Secret est rempli en deux temps, pour que personne n'ait besoin de plus de droits que nécessaire.
Les valeurs ne passent ni par un fichier ni par l'historique du shell, et ne sont jamais affichées.

### 3.1 Clés d'infrastructure (OPS ayant accès à `foodrescue-infra`, sur k3s-1)

Pour chaque service, copier depuis `foodrescue-infra` **uniquement** les clés dont il a besoin :

| Secret | `SPRING_DATASOURCE_PASSWORD` ← `postgres-credentials` | `SPRING_RABBITMQ_USERNAME` / `_PASSWORD` ← `rabbitmq-credentials` |
|---|---|---|
| auth-service-runtime | `PASSWORD_AUTH` | — |
| offer-service-runtime | `PASSWORD_OFFERS` | — |
| product-service-runtime | `PASSWORD_PRODUCTS` | — |
| delivery-service-runtime | `PASSWORD_DELIVERIES` | `RABBITMQ_APP_USER` / `RABBITMQ_APP_PASS` |
| user-service-runtime | `PASSWORD_USERS` | idem |
| reservation-service-runtime | `PASSWORD_RESERVATIONS` | idem |
| payment-service-runtime | `PASSWORD_PAYMENTS` | idem |
| notification-service-runtime | — | idem |

Les services utilisent le compte RabbitMQ **applicatif** (`RABBITMQ_APP_*`), jamais le compte administrateur
(`RABBITMQ_DEFAULT_*`, réservé à l'OPS). Voir 3.4.

Pourquoi pas un accès en lecture à `postgres-credentials` pour les autres membres OPS : un RBAC
`resourceNames` donne accès au Secret entier, donc aussi au mot de passe du super-utilisateur PostgreSQL,
ce qui casserait l'isolation « une base par service ».

### 3.2 Clés applicatives (membre OPS ayant `create`/`patch` sur les Secrets de `foodrescue-app`)

Ajoutées avec `kubectl patch`, sans toucher aux clés d'infrastructure :

```bash
# JWT_SECRET : une seule valeur, commune aux 7 services JWT (notification n'en a pas)
JWT=$(openssl rand -base64 48 | tr -d '\n' | base64 -w0)
for s in auth offer product delivery user reservation payment; do
  kubectl -n foodrescue-app patch secret $s-service-runtime --type merge \
    --patch-file <(printf '{"data":{"JWT_SECRET":"%s"}}' "$JWT")
done
unset JWT

# Stripe (payment) : clés de TEST uniquement, saisies sans écho, en collant seulement la valeur
read -rsp "STRIPE_SECRET_KEY: " A; echo; read -rsp "STRIPE_PUBLISHABLE_KEY: " B; echo; read -rsp "STRIPE_WEBHOOK_SECRET: " C; echo
echo ${#A} ${#B} ${#C}     # contrôle des longueurs avant d'envoyer (ex. 107 107 70)
kubectl -n foodrescue-app patch secret payment-service-runtime --type merge --patch-file <(printf \
  '{"data":{"STRIPE_SECRET_KEY":"%s","STRIPE_PUBLISHABLE_KEY":"%s","STRIPE_WEBHOOK_SECRET":"%s"}}' \
  "$(printf %s "$A"|base64 -w0)" "$(printf %s "$B"|base64 -w0)" "$(printf %s "$C"|base64 -w0)")
unset A B C

# Mail : MAIL_USERNAME (reservation, notification) et MAIL_PASSWORD (notification)
read -rp "MAIL_USERNAME: " U; read -rsp "MAIL_PASSWORD: " P; echo
U64=$(printf %s "$U"|base64 -w0); P64=$(printf %s "$P"|base64 -w0)
kubectl -n foodrescue-app patch secret reservation-service-runtime --type merge --patch-file <(printf '{"data":{"MAIL_USERNAME":"%s"}}' "$U64")
kubectl -n foodrescue-app patch secret notification-service-runtime --type merge --patch-file <(printf '{"data":{"MAIL_USERNAME":"%s","MAIL_PASSWORD":"%s"}}' "$U64" "$P64")
unset U P U64 P64
```

État actuel :
- **Mail** : valeurs fictives (`test@example.com`). Les pods démarrent, mais aucun e-mail n'est envoyé.
  Pour la démo, utiliser un compte Gmail dédié à l'équipe (validation en deux étapes + mot de passe
  d'application), jamais le compte personnel d'un membre.
- **`STRIPE_WEBHOOK_SECRET`** : le `whsec_` de `stripe listen` ne vaut que pour le poste local. Sur le cluster,
  il faudra un endpoint créé dans le dashboard Stripe (mode test) vers l'URL HTTPS publique
  `…/api/payments/webhook`, une fois le WAF en place (SCRUM-58). Son `whsec_` est stable : le remplacer alors dans
  `payment-service-runtime`.

### 3.3 Vérification

Affiche les noms et tailles des clés, jamais les valeurs. Chaque Secret doit correspondre au tableau de
`deploy/k8s/apps/README.md`, sans clé à `0 bytes` :

```bash
for s in auth offer product delivery user reservation payment notification; do
  echo "== $s"; kubectl -n foodrescue-app describe secret $s-service-runtime | sed -n '/^Data/,$p' | tail -n +3
done
```

### 3.4 Compte RabbitMQ applicatif

| Compte | Clés dans `rabbitmq-credentials` | Droits | Utilisé par |
|---|---|---|---|
| administrateur (`foodrescue`) | `RABBITMQ_DEFAULT_USER` / `RABBITMQ_DEFAULT_PASS` | tous, console de gestion | OPS uniquement |
| applicatif (`foodrescue-app`) | `RABBITMQ_APP_USER` / `RABBITMQ_APP_PASS` | aucun tag ; configure / write / read limités à `delivery.*`, `driver.*`, `notification.*` sur le vhost `/` | les 5 services AMQP |

Les préfixes correspondent aux seuls exchanges et files déclarés dans le code. Un nouvel exchange ou une nouvelle
file avec un autre préfixe demande d'élargir ces droits (`set_permissions` ci-dessous).

**Recréer le compte** (OPS ayant accès à `foodrescue-infra`, sur k3s-1). RabbitMQ ne recrée tout seul que le compte
administrateur (`RABBITMQ_DEFAULT_*`). Si le volume de RabbitMQ (`data-rabbitmq-0`) est supprimé ou réinitialisé,
le compte applicatif disparaît et les services échouent avec `ACCESS_REFUSED`. On le recrée avec le mot de passe déjà
stocké dans `rabbitmq-credentials`, sans toucher aux Secrets `<service>-runtime` :

```bash
NS=foodrescue-infra
U=$(kubectl -n $NS get secret rabbitmq-credentials -o jsonpath='{.data.RABBITMQ_APP_USER}' | base64 -d)
# Mot de passe lu sur l'entrée standard : il n'apparaît ni dans la ligne de commande ni dans l'historique
kubectl -n $NS get secret rabbitmq-credentials -o jsonpath='{.data.RABBITMQ_APP_PASS}' | base64 -d \
  | kubectl -n $NS exec -i rabbitmq-0 -- rabbitmqctl add_user "$U"
RE='^(delivery|driver|notification)\..*'
kubectl -n $NS exec rabbitmq-0 -- rabbitmqctl set_permissions -p / "$U" "$RE" "$RE" "$RE"
kubectl -n $NS exec rabbitmq-0 -- rabbitmqctl set_user_tags "$U"      # aucun tag : pas d'accès administrateur
unset U RE
```

Vérification :
```bash
kubectl -n foodrescue-infra exec rabbitmq-0 -- rabbitmqctl list_users           # foodrescue-app avec []
kubectl -n foodrescue-infra exec rabbitmq-0 -- rabbitmqctl list_permissions -p /
```

Si le compte n'a jamais existé (nouveau cluster), générer d'abord le mot de passe et l'ajouter au Secret, puis
le copier dans les 5 Secrets `<service>-runtime` (3.1) avant de lancer les commandes ci-dessus :
```bash
PW=$(openssl rand -base64 32 | tr -d '/+=\n' | cut -c1-24)
kubectl -n foodrescue-infra patch secret rabbitmq-credentials --type merge --patch-file <(printf \
  '{"data":{"RABBITMQ_APP_USER":"%s","RABBITMQ_APP_PASS":"%s"}}' "$(printf foodrescue-app | base64 -w0)" "$(printf %s "$PW" | base64 -w0)")
unset PW
```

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
| RabbitMQ (compte applicatif) | nouveau mot de passe lu sur l'entrée standard : `... \| kubectl -n foodrescue-infra exec -i rabbitmq-0 -- rabbitmqctl change_password foodrescue-app`, puis `RABBITMQ_APP_PASS` dans `rabbitmq-credentials` et `SPRING_RABBITMQ_PASSWORD` dans les 5 `<service>-runtime`, puis redémarrage des services | même raison : le mot de passe est enregistré dans RabbitMQ |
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
