# Network Policies (SCRUM-36)

Tout est refusé par défaut dans `foodrescue-app` et `foodrescue-infra`, puis seuls les flux réellement utilisés
par l'application sont autorisés. Les flux ont été relevés dans le code : clients Feign, routes de la Gateway,
connexions PostgreSQL et RabbitMQ.

| Fichier | Contenu | Appliqué par |
|---|---|---|
| `cilium-dns.yaml` | DNS vers kube-dns uniquement, avec inspection DNS | administrateur du cluster, **en premier** |
| `cilium-payment-stripe.yaml` | sortie de payment-service vers `api.stripe.com:443` uniquement | administrateur du cluster |
| `cilium-stripe-listener.yaml` | sortie du relais stripe-listener vers `api.stripe.com` et `stripecli-ws-*.stripe.com`, port 443 uniquement (SCRUM-58) | administrateur du cluster |
| `cilium-offer-service-http.yaml` | seule règle d'entrée d'offer-service, filtrée au niveau HTTP (L7) | administrateur du cluster |
| `foodrescue-app.yaml` | 12 NetworkPolicies standard : refus par défaut, Eureka, Gateway, Feign, sorties PostgreSQL / RabbitMQ | OPS de `foodrescue-app`, **après** `cilium-dns.yaml` |
| `foodrescue-infra.yaml` | refus par défaut, DNS, entrées PostgreSQL et RabbitMQ | administrateur du cluster |
| `cilium-edge.yaml` | DNS vers kube-dns uniquement (sans inspection DNS), entrée du WAF depuis l'hôte k3s-3 (tailscale serve), sortie de Traefik vers l'API Kubernetes | administrateur du cluster, **avant** `foodrescue-edge.yaml` |
| `foodrescue-edge.yaml` | refus par défaut ; WAF -> Traefik -> api-gateway / frontend uniquement | OPS de `foodrescue-edge` |
| `cilium-monitoring.yaml` | sorties du monitoring vers l'API Kubernetes, le kubelet (10250) et Hubble (9965) (SCRUM-75) | administrateur du cluster, **avant** `monitoring.yaml` |
| `monitoring.yaml` | refus par défaut dans `monitoring` et `monitoring-collecte` ; Alloy -> Loki, Grafana -> Prometheus / Loki, Prometheus -> cibles (SCRUM-75) | administrateur du cluster |
| `test-blocage-hubble.yaml` | test isolé de blocage dans un namespace jetable (SCRUM-73) | — |

Ordre d'application : `cilium-dns.yaml`, puis les autres règles Cilium de `foodrescue-app`, puis `foodrescue-app.yaml` et
`foodrescue-infra.yaml`. Monitoring : `cilium-monitoring.yaml` puis `monitoring.yaml`. Appliquer le refus par défaut sans la règle DNS couperait la résolution de noms de tous les pods.

Règles à respecter en modifiant ces fichiers :
- aucune NetworkPolicy standard ne doit ouvrir le port 8081 d'offer-service : une règle L4 sans filtre HTTP
  annulerait la protection des routes de stock ;
- aucune sortie vers `0.0.0.0/0` ou `world` : les sorties Internet se font par nom de domaine (`toFQDNs`) ;
- le DNS ne va que vers kube-dns. `rules.dns` (proxy DNS de Cilium) est obligatoire dans `foodrescue-app`, car la règle
  `toFQDNs` de Stripe en dépend ; `foodrescue-edge` n'a pas de `toFQDNs` et s'en passe ;
- `toFQDNs` compare le nom exact demandé par le pod. Un pod qui sort vers Internet doit donc avoir `ndots: "2"` dans
  `dnsConfig` (voir `payment-service.yaml`), sinon il demande d'abord `api.stripe.com.localdomain`, qui est refusé.

Prérequis des règles avec proxy (`rules.dns`, `toFQDNs`, règles HTTP L7) : `net.ipv4.conf.all.src_valid_mark` doit
valoir 0 sur chaque nœud. Tailscale le met à 1, et les proxys de Cilium ne reçoivent alors plus rien (DNS en
`timed out`, HTTP sans réponse). `infra/scripts/install-garde-tailscale.sh` s'en charge ; détails et vérification dans
`docs/ops/installation-cluster.md`, section « Garde src_valid_mark ».

Argo CD n'a pas le droit de gérer ces objets (AppProject et Role limités) : un déploiement applicatif ne peut pas
ouvrir le réseau.

## Flux autorisés

| Source | Destination | Port | Pourquoi |
|---|---|---|---|
| tous les pods | CoreDNS (`kube-system`) | 53 | résolution des noms |
| hôte k3s-3 (tailscale serve, HTTPS du tailnet) | WAF (`foodrescue-edge`) | 8080 | entrée unique du cluster |
| WAF | Traefik interne (`foodrescue-edge`) | 8000 | requêtes filtrées |
| Traefik interne | API Kubernetes | 6443 | lecture des Ingress |
| Traefik interne | api-gateway, frontend | 8080 | routage `/api` et `/` |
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
| stripe-listener | `api.stripe.com`, `stripecli-ws-*.stripe.com` | 443 | réception des confirmations de paiement |
| stripe-listener | payment-service | 8086 | transmission des confirmations (`/api/payments/webhook`) |
| Job d'initialisation, sauvegardes | PostgreSQL | 5432 | administration des bases |
| Prometheus (`monitoring`) | microservices sauf offer-service, frontend et eureka-server | port du service | `/actuator/prometheus` |
| Prometheus | offer-service | 8081 | règle L7 : `GET /actuator/prometheus` uniquement |
| Prometheus | RabbitMQ | 15692 | métriques (plugin `rabbitmq_prometheus`) |
| Prometheus | kube-state-metrics, kubelet, Hubble, API Kubernetes | 8080, 10250, 9965, 6443 | état du cluster, CPU / mémoire, flux réseau |
| Alloy (`monitoring-collecte`) | Loki | 3100 | envoi des logs |
| Grafana | Prometheus, Loki | 9090, 3100 | tableaux de bord |

Règle HTTP (L7) sur offer-service : `PUT /api/offers/{id}/decrement` et `/increment` (gestion du stock) ne sont
acceptés que depuis reservation-service. Depuis la Gateway, seules les routes publiques passent.

Non couvert pour l'instant :
- SMTP de notification-service : identifiants fictifs, à ajouter avec un vrai compte (`smtp.gmail.com:587`) ;
- métriques de PostgreSQL : pas d'exportateur déployé (seuls ses logs sont collectés) ;

## Validation avant application

```bash
kubectl apply --dry-run=server -f deploy/k8s/security/network-policies/foodrescue-app.yaml        # OPS de foodrescue-app
kubectl apply --dry-run=server -f deploy/k8s/security/network-policies/cilium-dns.yaml \
  -f deploy/k8s/security/network-policies/cilium-payment-stripe.yaml \
  -f deploy/k8s/security/network-policies/cilium-stripe-listener.yaml \
  -f deploy/k8s/security/network-policies/cilium-offer-service-http.yaml                         # administrateur
kubectl apply --dry-run=server -f deploy/k8s/security/network-policies/foodrescue-infra.yaml      # administrateur
```

## Preuve avec Hubble (après le déploiement des applications, SCRUM-37)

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

Sortie Internet : seul Stripe est joignable, et seulement depuis payment-service et le relais stripe-listener.
```bash
hubble observe -n foodrescue-app --to-fqdn api.stripe.com --last 10
```
