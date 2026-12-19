# Food Rescue Platform

Plateforme qui relie des commerçants ayant des invendus alimentaires à des utilisateurs qui les réservent,
les paient et les récupèrent ou se les font livrer. Projet académique, ENSA Marrakech (filière GCDSTE).

Architecture : microservices Spring Boot (Java 21, Eureka, API Gateway, RabbitMQ, PostgreSQL) et frontend
React + TypeScript + Vite.

## Démarrer en local

Guide complet : [docs/installation-locale.md](docs/installation-locale.md)

```powershell
Copy-Item .env.example .env      # puis renseigner JWT_SECRET (voir le guide)
docker compose up -d
cd food-rescue-frontend; npm ci; npm run dev
```

Application : http://localhost:5173 — API Gateway : http://localhost:8080 — Eureka : http://localhost:8761

## Documentation

| Sujet | Document |
|---|---|
| Installation et lancement local | [docs/installation-locale.md](docs/installation-locale.md) |
| Décision de déploiement (ADR) | [docs/adr/ADR-001-deployment-strategy.md](docs/adr/ADR-001-deployment-strategy.md) |
| Architecture : composants, parcours, sécurité, limites | [docs/architecture/README.md](docs/architecture/README.md) |
| Pipeline CI/CD, publication, retour arrière | [docs/ops/guide-cicd.md](docs/ops/guide-cicd.md) |
| Exploitation : contrôles, dépannage, incidents | [docs/ops/guide-exploitation.md](docs/ops/guide-exploitation.md) |
| Cluster K3s, accès de l'équipe OPS | [docs/ops/installation-cluster.md](docs/ops/installation-cluster.md) |
| Cilium et Hubble | [docs/ops/cilium-hubble.md](docs/ops/cilium-hubble.md) |
| PostgreSQL et RabbitMQ sur K3s | [docs/ops/postgres-rabbitmq.md](docs/ops/postgres-rabbitmq.md) |
| Sauvegarde et restauration | [docs/ops/sauvegarde-restauration.md](docs/ops/sauvegarde-restauration.md) |
| Manifests des applications | [deploy/k8s/apps/README.md](deploy/k8s/apps/README.md) |
| Argo CD (GitOps) | [deploy/k8s/argocd/README.md](deploy/k8s/argocd/README.md) |

## Règles du dépôt

- Aucun secret dans Git : `.env` (local) et Secrets Kubernetes (cluster) restent hors du dépôt.
- Une branche et une Pull Request relue par ticket Jira (`SCRUM-XX description`).
- Images déployées référencées par digest, jamais `latest`.
