# GitOps workflow

Schéma cible proposé ; au 12 décembre 2026, le pipeline officiel inclut Maven/SonarQube, build/lint frontend, Gitleaks, Trivy informatif et gate image CRITICAL corrigible avec exceptions. Publication Java uniquement sur main hors PR, tags SHA et latest. Gate global et image frontend restent à coordonner.

```mermaid
flowchart TD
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
 R[Git revert release] --> P
```

Aucune publication depuis une PR. Le durcissement des gates restants et l'utilisation exclusive de SHA/digests dans les manifests restent à valider.

## Conditions de promotion pour SCRUM-59 et SCRUM-60

- Vérifier la provenance des 11 images applicatives et leurs digests. Écarter les tags flottants et les fichiers de revue contenant des images fictives ou zéro réplique.
- Vérifier le namespace, les labels, les références aux Secrets et le stockage selon [l’ADR](../adr/ADR-001-deployment-strategy.md). L’application Argo CD des microservices doit rester séparée des StatefulSets de Mounir.
- Commencer par une synchronisation manuelle. Exclure le PVC `product-uploads` de toute suppression automatique. Vérifier aussi la rétention du volume avant une suppression manuelle.
- Faire relire le revert via une PR. Le retour à une image antérieure ne restaure ni les bases ni les médias. Vérifier les migrations et la compatibilité des données séparément.
