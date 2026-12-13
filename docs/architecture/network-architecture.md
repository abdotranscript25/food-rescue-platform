# Network architecture

Schéma cible proposé, non déployé. Voir ADR pour les contraintes et limites.

```mermaid
flowchart TD
 U[Client autorisé tailnet] -->|HTTPS 443| W[WAF sur agent désigné]
 W --> I[Traefik ClusterIP]
 I --> F[Frontend]
 I --> G[API Gateway]
 G --> APP[Services app / Eureka / Payment / Delivery]
 APP --> DATA[7 PostgreSQL / RabbitMQ]
 subgraph VPN[Tailscale - réseau privé entre VM]
 S[k3s-1 Server] --- A[k3s-2 Agent]
 S --- B[k3s-3 Agent]
 A --- B
 end
 subgraph CNI[Cilium - réseau pods]
 I
 F
 G
 APP
 DATA
 end
 VPN -. transport sous-jacent .-> CNI
 APP -->|HTTPS sortant contrôlé| ST[Stripe mode test]
 APP -->|SMTP sortant contrôlé| SMTP[SMTP test]
 OPS[OPS autorisé] -->|API privée 6443| S
```

Le webhook Stripe requiert une stratégie de test et, si nécessaire, une entrée HTTPS publique protégée par le WAF ; aucun contournement direct.
