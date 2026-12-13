# Deployment architecture

Schéma cible proposé, non déployé. Voir ADR pour les contraintes et limites.

```mermaid
flowchart TD
 U[Utilisateur autorisé] -->|HTTPS privé| W[WAF CRS]
 subgraph C[Cluster K3s - Cilium]
 subgraph N1[k3s-1 Mounir Server]
 K[Control plane SQLite]
 D[7 PostgreSQL - PVC locaux]
 R[RabbitMQ - PVC local]
 end
 subgraph N2[k3s-2 Malak Agent - placement indicatif]
 W --> T[Traefik interne]
 T --> F[Frontend]
 M[Monitoring]
 A[Auth / Payment]
 end
 subgraph N3[k3s-3 Hiba Agent - placement indicatif]
 G[Gateway]
 E[Eureka]
 B[User / Offer / Product / Reservation / Notification / Delivery]
 CD[Argo CD]
 end
 T --> G
 G --> A
 G --> B
 A --> E
 B --> E
 A --> R
 A --> D
 B --> D
 B --> R
 end
```

Actualisation du 12 décembre : product-service nécessite également un PVC local `product-uploads` monté sur `/app/uploads` sur son agent, avec affinité, sauvegarde et restauration. Les volumes de monitoring sont distincts. Topologie inchangée.
