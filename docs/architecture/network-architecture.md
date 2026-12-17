# Flux réseau de Food Rescue

Cible du 16 décembre 2026. Les VM communiquent via Tailscale. Cilium assure le réseau des pods. Le WAF constitue l’unique entrée applicative. Le [modèle serveur](../../infra/k3s/config-server.yaml.example) désactive Traefik intégré. Valider avec Malak le contrôleur interne dédié, les certificats et le filtrage avant toute exposition.

```mermaid
flowchart TD
 U[Client autorisé] -->|HTTPS 443| W[WAF]
 W --> T[Traefik interne ClusterIP]
 T -->|/| F[React]
 T -->|/api| G[Gateway 8080]
 G --> M[Services métier]
 G --> E[Eureka 8761]
 M --> E
 M -->|7 services| P[PostgreSQL 5432]
 M -->|5 services| R[RabbitMQ 5672]
 M -->|Payment| S[Stripe test HTTPS]
 M -->|Notification| N[SMTP test 587]
```

Les Services de données restent dans `foodrescue-infra`. Utiliser `postgres.foodrescue-infra.svc.cluster.local` et `rabbitmq.foodrescue-infra.svc.cluster.local` depuis `foodrescue-app`. Vérifier le domaine DNS et les flux autorisés depuis chaque agent avec Hubble. Le port de gestion RabbitMQ reste réservé aux opérations internes.

Le webhook Stripe de test doit emprunter le WAF. Vérifier la signature et l’idempotence avant la recette. Pour les flux par service, voir les [contrats de l’ADR](../adr/ADR-001-deployment-strategy.md).
