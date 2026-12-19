# Architecture de Food Rescue (SCRUM-39)

Vue d'ensemble du système : ses composants, leurs échanges, la sécurité et les limites connues. Relevé dans le code et les
manifests le 19 décembre 2026. Pour approfondir :

| Sujet | Document |
|---|---|
| Choix de déploiement et alternatives étudiées | [ADR-001](../adr/ADR-001-deployment-strategy.md) |
| Placement sur les trois nœuds | [deployment-architecture.md](deployment-architecture.md) |
| Flux réseau | [network-architecture.md](network-architecture.md) |
| GitOps | [gitops-workflow.md](gitops-workflow.md) |
| Routes de l'API et droits par route | [docs/api](../api/README.md) |

## 1. Le système en bref

Des commerçants publient leurs invendus alimentaires à prix réduit. Des clients les réservent, paient en ligne, puis les
retirent en magasin ou se les font livrer.

| Rôle | Ce qu'il fait |
|---|---|
| `CONSUMER` | réserve, paie, donne un avis |
| `MERCHANT` | gère ses produits et ses offres, suit les réservations de ses offres |
| `DRIVER` | accepte et effectue des livraisons |
| `ADMIN` | administre la plateforme |
| `SYSTEM` | interne : un service qui en appelle un autre, jamais un utilisateur |

**Technologies :** React 19 et TypeScript (Vite), Java 21 et Spring Boot 3.5, Spring Cloud Gateway, Eureka, PostgreSQL 16,
RabbitMQ 3.13, Stripe (mode test). Déploiement : K3s, Cilium, Argo CD, Tailscale.

## 2. Composants

```mermaid
flowchart TD
 U[Navigateur] --> E["Entrée HTTPS<br/>WAF puis Traefik"]
 E -->|/| F[Frontend React]
 E -->|/api| G[API Gateway]
 G --> AU[auth]
 G --> US[user]
 G --> PR[product]
 G --> OF[offer]
 G --> RE[reservation]
 G --> PA[payment]
 G --> DE[delivery]
 AU --> US
 OF --> PR
 RE --> OF
 RE --> US
 PA --> RE
 PA --> OF
 PA --> US
 DE --> RE
 PA --> ST[Stripe]
 US -.-> MQ[(RabbitMQ)]
 RE -.-> MQ
 PA -.-> MQ
 MQ -.-> DE
 MQ -.-> NO[notification]
 NO --> SM[Serveur mail]
```

Trait plein : appel HTTP. Pointillé : événement RabbitMQ. Eureka, auquel la Gateway et les huit services métier
s'inscrivent pour se trouver, n'est pas dessiné.

| Service | Port | Responsabilité | Base |
|---|---|---|---|
| api-gateway | 8080 | entrée de l'API : routage, CORS, limite de connexion, protection CSRF | — |
| discovery-service (Eureka) | 8761 | annuaire des services | — |
| auth-service | 8083 | comptes, connexion, MFA, jetons | `foodrescue_auth` |
| user-service | 8084 | profils, adresses, disponibilité des livreurs | `foodrescue_users` |
| product-service | 8087 | produits et leurs images | `foodrescue_products` |
| offer-service | 8081 | offres, stock, avis | `foodrescue_offers` |
| reservation-service | 8082 | réservations, frais de livraison | `foodrescue_reservations` |
| payment-service | 8086 | paiement Stripe et webhook | `foodrescue_payments` |
| delivery-service | 8088 | livraisons et livreurs | `foodrescue_deliveries` |
| notification-service | 8085 | e-mails | — |

## 3. Principes

- **Une base par service.** Aucun service ne lit la base d'un autre : il passe par son API. Sur le cluster, les sept bases
  partagent une instance PostgreSQL, avec un compte dédié par base.
- **HTTP quand la réponse est nécessaire tout de suite** (stock, prix, profil), **RabbitMQ quand le travail peut attendre**
  (e-mail, création d'une livraison).
- **Le serveur ne croit pas le navigateur** : identité, prix total et frais de livraison sont recalculés côté serveur.
- **Pas de transaction commune** entre services : en cas d'échec, l'étape précédente est compensée (le stock est remis en vente).

### Événements RabbitMQ

| Exchange → file | Émetteur | Consommateur | Contenu |
|---|---|---|---|
| `notification.exchange` → `notification.queue` | reservation | notification | réservation confirmée, annulée ou terminée |
| `delivery.exchange` → `delivery.queue` | payment | delivery | livraison à créer (adresses, coordonnées) |
| `driver.exchange` → `driver.sync.queue` | user | delivery | profil et disponibilité d'un livreur |

Les files sont durables. notification-service essaie trois fois un message en erreur, puis l'abandonne.

## 4. Parcours principal : réserver et payer

```mermaid
sequenceDiagram
 actor C as Client
 participant R as reservation
 participant O as offer
 participant P as payment
 participant S as Stripe
 participant Q as RabbitMQ
 participant D as delivery
 C->>R: Réserver
 R->>O: Vérifier l'offre, réduire le stock
 R-->>C: Réservation PENDING
 C->>P: Payer
 P->>R: Lire le montant officiel
 P->>S: Créer la session de paiement
 C->>S: Payer par carte
 S->>P: Webhook signé
 P->>R: Confirmer (CONFIRMED)
 R->>Q: Événement pour l'e-mail
 opt Livraison à domicile
  P->>Q: Événement de livraison
  Q->>D: Créer la livraison (PENDING)
 end
```

| Objet | États |
|---|---|
| Réservation | `PENDING` → `CONFIRMED` → `COMPLETED`, ou `CANCELLED` |
| Livraison | `PENDING` → `ASSIGNED` → `PICKED_UP` → `DELIVERED`, ou `CANCELLED` |
| Paiement | `PENDING` → `SUCCESS` ou `FAILED` |

- **Retrait en magasin** : le commerçant de l'offre clôture la réservation.
- **Livraison** : le livreur assigné termine sa course, puis delivery-service clôture la réservation.
- **Paiement abandonné** : la session Stripe expire après 35 minutes et la réservation est annulée. Par sécurité,
  reservation-service annule aussi toute réservation impayée après 40 minutes. Le stock est remis en vente.
- **Webhook reçu deux fois** : le second est ignoré.

## 5. Sécurité

Chaque couche suppose que la précédente peut échouer.

| Couche | Protection |
|---|---|
| Accès | adresse joignable uniquement depuis le réseau Tailscale, en HTTPS |
| WAF | ModSecurity et règles OWASP CRS, en détection pour l'instant |
| Gateway | origines autorisées (CORS), contrôle de provenance (CSRF), 30 tentatives de connexion par minute et par adresse, routes internes de stock bloquées |
| Services | chaque service vérifie lui-même le jeton, le rôle et le propriétaire de la donnée |
| Réseau | Cilium : tout est refusé, sauf les flux listés ; les routes de stock n'acceptent que reservation-service |
| Conteneurs des applications | utilisateur non root, système de fichiers en lecture seule, aucune capacité Linux |
| Secrets | hors de Git, un Secret par service avec ses seules clés, chiffrés dans K3s |
| Chaîne de livraison | tests, SonarCloud, Gitleaks, Trivy, images déployées par digest |

**Connexion :**
1. Le mot de passe est vérifié (BCrypt). Cinq échecs bloquent le compte 15 minutes.
2. Si la MFA est active, un jeton provisoire de 5 minutes ne permet que de saisir le code. Un code ne sert qu'une fois.
3. La session est un jeton JWT de 24 heures, dans un cookie `HttpOnly` et `SameSite=Lax`, `Secure` sur le cluster :
   le code JavaScript ne peut pas le lire.
4. La Gateway transmet ce jeton aux services dans l'en-tête `Authorization`.

Pour leurs échanges internes, les services utilisent un jeton `ROLE_SYSTEM` valable une minute.

Détails : [WAF et entrée](../../deploy/k8s/edge/README.md),
[Network Policies](../../deploy/k8s/security/network-policies/README.md), [secrets](../ops/gestion-secrets.md).

## 6. Environnements

| | Local (Docker Compose) | Cluster K3s |
|---|---|---|
| Entrée | Gateway sur le port 8080, frontend Vite sur 5173 | HTTPS, WAF, Traefik |
| PostgreSQL | sept conteneurs | une instance, sept bases |
| Déploiement | `docker compose up` | PR de promotion, puis Argo CD |
| Supervision | Prometheus et Grafana (facultatif) | Hubble et journaux, pas d'alertes |

Installation locale : [installation-locale.md](../installation-locale.md).

## 7. Limites connues

| Limite | Conséquence | Piste |
|---|---|---|
| L'adresse du cluster est privée : Stripe ne peut pas y envoyer son webhook | un paiement n'est confirmé que si `stripe listen` tourne sur k3s-3 ; sinon la réservation est annulée après 40 minutes | adresse publique limitée au webhook ([procédure actuelle](../ops/stripe-webhook.md)) |
| Si RabbitMQ est indisponible juste après un paiement, l'événement de livraison est perdu | commande payée sans livraison créée | enregistrer l'événement en base avant de l'envoyer |
| Paiement reçu pour une réservation déjà annulée : seul un message d'erreur est journalisé | remboursement à faire à la main dans Stripe | remboursement automatique |
| k3s-1 porte le serveur K3s, PostgreSQL et RabbitMQ | sa panne arrête toute l'application | accepté pour un projet académique ; sauvegardes quotidiennes |
| Images des produits sur le disque d'un seul nœud, sans sauvegarde | perdues avec ce nœud | stockage objet ou copie régulière |
| Compteurs de la limite de connexion en mémoire | valables pour une seule instance de la Gateway | stockage partagé (Redis) |
| Le même `JWT_SECRET` signe et vérifie dans sept services | un service compromis peut fabriquer des jetons | signature asymétrique (RS256) |
| Schéma des bases géré par Hibernate (`ddl-auto: update`) | pas de retour arrière du schéma | Flyway |
| Route `/api/partners` et `PartnerClient` sans service correspondant | code inutilisé | à supprimer |
