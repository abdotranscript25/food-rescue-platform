# Déploiement de Food Rescue sur K3s

Cible du 16 décembre 2026 • 10 applications Java, React et deux StatefulSets. Les outils OPS et le Job d’initialisation sont hors décompte. Ce schéma décrit les responsabilités et les contraintes de placement.

```mermaid
flowchart TD
 subgraph AG["k3s-2 Hiba et k3s-3 Malak · foodrescue/role=app"]
   subgraph APP["foodrescue-app"]
     F[React]
     G[Gateway]
     E[Eureka]
     M[7 services métier hors Product]
     P[Product]
     P --> V["product-uploads · 2 Gi proposés"]
     G --> M
     G --> P
     G --> E
     M --> E
     P --> E
   end
 end
 subgraph S["k3s-1 Mounir · foodrescue/role=infra"]
   K[Serveur K3s et SQLite]
   subgraph INF["foodrescue-infra"]
     D["PostgreSQL · 7 bases · 10 Gi"]
     R["RabbitMQ · 2 Gi"]
     J[Job initialisation] --> D
   end
 end
 M -->|6 services| D
 P --> D
 M -->|5 services| R
```

Le scheduler répartit les applications entre les agents. Le PVC `product-uploads` prévu dans SCRUM-59 appartient à `foodrescue-app` et se monte dans `/app/uploads`. Avec `local-path`, le disque de l’agent porteur doit rester disponible. Les volumes de PostgreSQL et RabbitMQ restent sur le serveur. Une panne de l’instance PostgreSQL touche les sept bases.

Voir les [flux via le WAF](network-architecture.md) et les [budgets de l’ADR](../adr/ADR-001-deployment-strategy.md).
