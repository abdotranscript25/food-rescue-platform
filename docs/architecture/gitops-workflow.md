# GitOps workflow

Schéma cible proposé ; au 12 décembre 2026, le pipeline officiel inclut Maven/SonarQube, build/lint frontend, Gitleaks, Trivy informatif et gate image CRITICAL corrigible avec exceptions. Publication Java uniquement sur main hors PR, tags SHA et latest. Gate global et image frontend restent à coordonner.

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

Aucune publication depuis une PR. Le durcissement des gates restants et l'utilisation exclusive de SHA/digests dans les manifests restent à valider.
