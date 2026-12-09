# GitOps workflow

Schéma cible proposé ; le pipeline officiel possède déjà les tests Maven/SonarQube, Trivy SCA et image, Gitleaks, tags SHA et latest, publication hors PR. Trivy reste informatif ; le gate global de publication et l'intégration frontend sont des améliorations à réaliser.

```mermaid
flowchart LR
 D[Développeur] --> PR[PR interne]
 PR --> CI[Tests et build + SonarQube]
 CI --> SC[Scans sécurité]
 SC --> RV[Review et merge]
 RV --> MC[CI sur main et contrôles requis]
 MC --> REG[Docker Hub tag SHA / digest]
 REG --> P[PR manifests]
 P -->|Review et merge| G[Git état désiré]
 G --> AR[Argo CD]
 AR --> K[K3s]
 REG --> K
 K --> OBS[Prometheus / Grafana / Loki / Hubble]
 R[Git revert release] --> G
```

Aucune publication depuis une PR. Le passage à une politique de scans bloquants et l'abandon du tag latest restent à valider.
