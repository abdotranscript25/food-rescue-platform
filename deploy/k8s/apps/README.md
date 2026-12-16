# SCRUM-59 • Manifests applicatifs de revue

**Ne pas appliquer `base/` ou `review/` au cluster et ne pas les synchroniser avec Argo CD.** Les Deployments demandent zéro réplique et référencent des images fictives. Une application de ces fichiers pourrait arrêter des services existants et créer un Ingress.

La base regroupe les dix applications Java, le frontend et le PVC Product. Le dossier `review/` ajoute la proposition de routage interne. Les namespaces et les StatefulSets restent sous la responsabilité de SCRUM-35 et SCRUM-62.

## Vérification locale

Depuis ce dossier en Bash avec Node.js, npm et kubectl, installer la dépendance de vérification hors du dépôt. La première commande Node analyse les sources. La seconde vérifie les objets produits par Kustomize.

```sh
set -e
work=$(mktemp -d)
npm install --prefix "$work" --ignore-scripts --no-audit --no-fund js-yaml@4.3.2
export NODE_PATH="$work/node_modules"
node check-review.cjs
kubectl kustomize review > "$work/review.yaml"
node check-review.cjs "$work/review.yaml"
```

Résultat attendu • 34 objets dans `foodrescue-app` avec 11 Deployments, 11 Services ClusterIP, 10 ConfigMaps, un PVC et un Ingress. Les vérifications locales ne démontrent pas le démarrage ni la connectivité.

## Contrat des Secrets pour SCRUM-36

Créer hors Git un Secret `<service>-runtime` dans `foodrescue-app` pour chacun des huit services ci-dessous. Les noms des clés sont identiques aux variables injectées. Chaque service reçoit les seules clés dont il a besoin.

- **DB** regroupe `SPRING_DATASOURCE_PASSWORD` et `JWT_SECRET`. Le rôle et la base sont dans la ConfigMap du service. Utiliser le mot de passe de son rôle dédié et une configuration JWT compatible entre services.
- **AMQP** regroupe `SPRING_RABBITMQ_USERNAME` et `SPRING_RABBITMQ_PASSWORD`.

| Secret | Groupes | Autres clés |
|---|---|---|
| auth-service-runtime | DB | — |
| offer-service-runtime | DB | — |
| product-service-runtime | DB | — |
| delivery-service-runtime | DB, AMQP | — |
| user-service-runtime | DB, AMQP | — |
| reservation-service-runtime | DB, AMQP | MAIL_USERNAME |
| notification-service-runtime | AMQP | MAIL_USERNAME, MAIL_PASSWORD |
| payment-service-runtime | DB, AMQP | STRIPE_SECRET_KEY, STRIPE_WEBHOOK_SECRET, STRIPE_PUBLISHABLE_KEY |

## Avant la recette sur K3s

1. Préparer un overlay de test distinct avec les images validées par digest, une réplique par application et des paramètres de test à la place des noms en `.invalid`. Confirmer pour React le port 8080, l’UID 10001, les répertoires inscriptibles et l’origine HTTPS au build. Utiliser Stripe en mode test uniquement.
2. Vérifier les labels `foodrescue/role=app`, le DNS de `foodrescue-infra`, le Job PostgreSQL et les autorisations réseau. Vérifier les neuf inscriptions Eureka et les appels Feign. Clarifier la dépendance Partner avec les développeurs.
3. Valider le provisionnement de `product-uploads` sur un agent, les droits sur `/app/uploads` et la persistance après recréation du pod. Le stockage local de 2 Gi lie Product à cet agent. Prévoir une sauvegarde hors machine.
4. Contrôler les endpoints Actuator avant de remplacer les probes TCP Java. Vérifier le rendu, la validation côté API Kubernetes puis les parcours métier. Confirmer la classe Traefik interne et le passage exclusif par le WAF avant toute exposition.
