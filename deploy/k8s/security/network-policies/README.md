# Network Policies (SCRUM-36)

Tout est refusé par défaut dans `foodrescue-app` et `foodrescue-infra`, puis seuls les flux réellement utilisés
par l'application sont autorisés. Les flux ont été relevés dans le code : clients Feign, routes de la Gateway,
connexions PostgreSQL et RabbitMQ.

| Fichier | Contenu | Appliqué par |
|---|---|---|
| `foodrescue-app.yaml` | refus par défaut, DNS, Eureka, Gateway, Feign, sorties PostgreSQL / RabbitMQ / Stripe, règle HTTP (L7) sur offer-service | OPS ayant les droits sur `foodrescue-app` |
| `foodrescue-infra.yaml` | refus par défaut, DNS, entrées PostgreSQL et RabbitMQ | OPS ayant les droits sur `foodrescue-infra` |
| `test-blocage-hubble.yaml` | test isolé de blocage dans un namespace jetable (SCRUM-73) | — |

Argo CD n'a pas le droit de gérer ces objets (AppProject et Role limités) : un déploiement applicatif ne peut pas
ouvrir le réseau.

## Flux autorisés

| Source | Destination | Port | Pourquoi |
|---|---|---|---|
| tous les pods | CoreDNS (`kube-system`) | 53 | résolution des noms |
| Traefik (`kube-system`) | api-gateway, frontend | 8080 | entrée HTTP du cluster |
| pods applicatifs | eureka-server | 8761 | enregistrement et découverte |
| api-gateway | auth, offer, reservation, payment, delivery, user, product | port du service | routes `/api/...` |
| auth-service | user-service | 8084 | création du profil à l'inscription |
| reservation-service | offer-service, user-service | 8081, 8084 | offre, stock, profil |
| payment-service | offer-service, reservation-service, user-service | 8081, 8082, 8084 | paiement d'une réservation |
| delivery-service | reservation-service | 8082 | fin de livraison |
| offer-service | product-service | 8087 | détail du produit |
| 7 services avec base | PostgreSQL (`foodrescue-infra`) | 5432 | données |
| delivery, user, reservation, payment, notification | RabbitMQ (`foodrescue-infra`) | 5672 | événements |
| payment-service | `api.stripe.com` | 443 | paiements Stripe (mode test) |
| Job d'initialisation, sauvegardes | PostgreSQL | 5432 | administration des bases |

Règle HTTP (L7) sur offer-service : `PUT /api/offers/{id}/decrement` et `/increment` (gestion du stock) ne sont
acceptés que depuis reservation-service. Depuis la Gateway, seules les routes publiques passent.

Non couvert pour l'instant :
- SMTP de notification-service : identifiants fictifs, à ajouter avec un vrai compte (`smtp.gmail.com:587`) ;
- Prometheus : aucune collecte de métriques n'est déployée sur le cluster ;
- le WAF (SCRUM-58) : quand il sera en place, `entree-depuis-traefik` devra n'accepter que lui.

## Validation avant application

```bash
kubectl apply --dry-run=server -f deploy/k8s/security/network-policies/foodrescue-app.yaml
kubectl auth can-i create networkpolicies -n foodrescue-app
kubectl auth can-i create ciliumnetworkpolicies.cilium.io -n foodrescue-app
```

## Preuve avec Hubble (une fois l'application déployée)

Flux autorisés : ils doivent apparaître en `FORWARDED`.
```bash
hubble observe -n foodrescue-app --verdict FORWARDED --last 50
hubble observe -n foodrescue-app --protocol http --last 20     # requêtes vues par la règle L7
```

Flux refusés : lancer un pod de test qui n'est autorisé nulle part, puis observer les `DROPPED`.
Le namespace applique le profil Pod Security `restricted` : le pod de test doit donc tourner sans root.
```bash
kubectl -n foodrescue-app run test-intrus --rm -it --restart=Never --image=curlimages/curl:8.10.1 \
  --labels=foodrescue/role=test --overrides='{"spec":{"securityContext":{"runAsNonRoot":true,"runAsUser":100,"seccompProfile":{"type":"RuntimeDefault"}},"containers":[{"name":"test-intrus","image":"curlimages/curl:8.10.1","stdin":true,"tty":true,"command":["curl","-m","5","http://offer-service:8081/api/offers"],"securityContext":{"allowPrivilegeEscalation":false,"capabilities":{"drop":["ALL"]}}}]}}'
# attendu : échec (DNS refusé, puis délai dépassé)
hubble observe -n foodrescue-app --verdict DROPPED --last 20
```

Règle L7 : depuis la Gateway, la route interne de stock doit être refusée avec un code 403 (`Access denied`)
(si l'image de la Gateway n'a pas `wget`, observer simplement les verdicts HTTP dans Hubble).
```bash
kubectl -n foodrescue-app exec deploy/api-gateway -- \
  wget -qO- --method=PUT http://offer-service:8081/api/offers/1/decrement   # attendu : 403
hubble observe -n foodrescue-app --protocol http --verdict DROPPED --last 10
```

Sortie Internet : seul `api.stripe.com` est joignable, et seulement depuis payment-service.
```bash
hubble observe -n foodrescue-app --to-fqdn api.stripe.com --last 10
```
