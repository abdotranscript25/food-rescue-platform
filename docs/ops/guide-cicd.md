# Guide CI/CD (SCRUM-42)

Du commit au cluster : ce que fait le pipeline, comment publier une version et comment revenir en arrière.
État vérifié le 19 décembre 2026. Pipeline : [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml).

## 1. Vue d'ensemble

```mermaid
flowchart LR
 B[Branche SCRUM-XX] --> PR[Pull Request]
 PR --> CI[CI : tests, qualité, sécurité]
 CI --> M[Merge sur main]
 M --> IMG[CI sur main : 11 images sur Docker Hub]
 IMG --> P[PR de promotion : digests]
 P --> A[Argo CD]
 A --> K[Cluster K3s]
```

Merger du code ne déploie rien : cela publie seulement des images. Le cluster ne change que lorsqu'une **PR de
promotion**, qui modifie les digests de la recette, est mergée puis synchronisée par Argo CD.

## 2. Travailler sur une branche

1. Partir de `main` à jour : `git switch main`, `git pull`, puis `git switch -c SCRUM-XX-sujet`.
2. Mettre la clé du ticket dans la branche, les commits et le titre de la PR.
3. Ouvrir la PR vers `main` et la faire relire par un autre membre.

Protection de `main` sur GitHub :

| Règle | État |
|---|---|
| Passage par une PR, pas de push forcé, pas de suppression de la branche | imposé |
| `Build, Test and SonarQube Analysis`, `Frontend (type-check, build, audit)`, `Secret Scanning (Gitleaks)` au vert | imposé |
| Relecture par un autre membre | **règle d'équipe** : GitHub ne l'impose pas (0 approbation exigée) |
| Jobs Docker (construction et scan des images) au vert | **à vérifier soi-même** : ils ne bloquent pas le merge |

## 3. Les jobs du pipeline

Déclenchement : chaque PR vers `main`, chaque push sur `main`, ou à la main (onglet Actions). Durée : environ 8 minutes.

| Job | Ce qu'il fait | Bloque si |
|---|---|---|
| Build, Test and SonarQube Analysis | compile et teste les 10 services Java, mesure la couverture, analyse SonarCloud | un test échoue ou le Quality Gate est refusé (dont couverture du nouveau code < 80 %) |
| Frontend (type-check, build, audit) | dépendances, types, build, lint | une de ces étapes échoue (`npm audit` est informatif) |
| Secret Scanning (Gitleaks) | cherche des secrets dans l'historique Git | un secret est trouvé |
| Docker Build, Scan and Push (×10) | construit l'image de chaque service et la scanne avec Trivy | une vulnérabilité **critique** a un correctif disponible |
| Frontend Docker Build, Scan and Push | même chose pour le frontend | même règle |

À savoir :
- Les images ne sont publiées que depuis `main`, jamais depuis une PR. Elles portent deux tags : le SHA du commit et `latest`.
- Les rapports Trivy sont téléchargeables 7 jours dans l'exécution (section « Artifacts »).
- Les exceptions Trivy sont dans [`.trivyignore`](../../.trivyignore), avec une justification et une date d'expiration.
- PR Dependabot ou venant d'un fork : le job Java et les images Java sont ignorés. Compiler et tester la branche avant de merger.
- Si plusieurs merges se suivent vite, GitHub peut annuler une exécution en attente sur `main` : un commit intermédiaire
  peut ne pas avoir d'images. Prendre le SHA de la dernière exécution entièrement verte.

## 4. Quand la CI échoue

| Symptôme | Que faire |
|---|---|
| Test en échec | lire le journal, ou télécharger l'artefact `test-reports` ; relancer en local : `mvn -B test` dans le dossier du service |
| Quality Gate refusé | ouvrir le lien SonarCloud de la PR ; le plus souvent, ajouter des tests sur les lignes non couvertes |
| Gitleaks trouve un secret | le considérer comme public : le changer d'abord ([gestion-secrets.md](gestion-secrets.md), section 5). Exclure une fausse alerte dans `.gitleaksignore` |
| Trivy bloque une image | mettre à jour la dépendance ou l'image de base. Exception seulement si la faille ne s'applique pas, justifiée et datée |
| `429 Too Many Requests` (Docker Hub) | relancer le job ; le pipeline utilise déjà un miroir. Le secret facultatif `DOCKER_FOOD_RESCUE_PULL_TOKEN` (lecture seule) réduit ce risque dans les PR |
| Frontend : `lint` ou types | `npm ci`, `npm run lint` et `npm run build` dans `food-rescue-frontend` |

## 5. Publier une version sur la recette

### 5.1 Adresse de l'API dans le frontend

L'adresse de l'API est écrite dans l'image du frontend **au moment du build**, depuis la variable GitHub `VITE_API_URL`.
Sans cette variable, l'image appelle `http://localhost:8080` : le site s'affiche, mais aucune donnée ne se charge.

Réglée depuis le 19 décembre 2026. Pour la modifier (administrateur du dépôt) : Settings → Secrets and variables → Actions → onglet **Variables** →
`VITE_API_URL` = `https://k3s-3.tail917879.ts.net`, sans `/` final. Relancer ensuite le pipeline sur `main`
pour publier une nouvelle image. Cette variable n'est pas un secret : elle est visible dans le navigateur.

### 5.2 Relever les digests

Sur `main`, attendre une exécution entièrement verte, puis relever le digest des 11 images de ce commit :

```bash
SHA=<SHA complet du commit de main>
for s in discovery-service api-gateway auth-service user-service offer-service reservation-service \
         product-service notification-service payment-service delivery-service food-rescue-frontend; do
  echo "docker.io/abdo202/$s@$(docker buildx imagetools inspect "abdo202/$s:$SHA" --format '{{.Manifest.Digest}}')"
done
```

Toujours un digest (`@sha256:…`), jamais `latest` : c'est la garantie de déployer exactement l'image testée.
Prendre les 11 images du **même** commit : certains services doivent évoluer ensemble.

**Exception : un seul service modifié.** Si le code d'un seul service a changé depuis les images en recette, ne changer
que son digest : les 10 autres images auraient le même code et leur promotion redémarrerait tout le site. Le vérifier
avant, en notant dans la PR le résultat de :

```bash
git diff --stat <SHA des images en recette> <SHA du nouveau build> -- . ':!deploy' ':!docs' ':!*.md'
```

Seuls les fichiers de ce service (et leurs tests) doivent apparaître. Exemple : PR #116 (notification-service).

### 5.3 PR de promotion et synchronisation

La génération du fichier de recette, sa vérification et la synchronisation sont décrites dans
[deploy/k8s/argocd/README.md](../../deploy/k8s/argocd/README.md). En résumé :

1. générer `deploy/k8s/apps/recette` avec `promote-apps.cjs`, puis contrôler avec `check-promotion.cjs` ;
2. ouvrir une PR dédiée, la faire relire et la merger ;
3. synchroniser (compte Argo CD autorisé : Mounir ou Hiba), puis attendre `Synced` et `Healthy` ;
4. tester les parcours : connexion, réservation, paiement de test, livraison.

## 6. Revenir en arrière

Annuler la PR de promotion avec `git revert`, par une nouvelle PR, puis synchroniser : les anciens digests reviennent.
Étapes complètes : [deploy/k8s/argocd/README.md](../../deploy/k8s/argocd/README.md), section « Retour arrière via Git ».

Le retour arrière ne restaure **ni les bases de données ni les images envoyées par les utilisateurs**. Si une base est
abîmée : [sauvegarde-restauration.md](sauvegarde-restauration.md).

## 7. Secrets et variables du pipeline

| Nom | Type | Rôle |
|---|---|---|
| `SONAR_TOKEN` | secret | analyse SonarCloud |
| `DOCKER_FOOD_RESCUE_USERNAME`, `DOCKER_FOOD_RESCUE_PASSWORD` | secrets | publication des images depuis `main` |
| `DOCKER_FOOD_RESCUE_PULL_TOKEN` | secret facultatif | téléchargement des images de base dans les PR |
| `VITE_API_URL` | variable | adresse de l'API dans le frontend (5.1) |

Rotation : [gestion-secrets.md](gestion-secrets.md), section 4.

## 8. Mises à jour des dépendances

Dependabot ouvre une fois par mois des PR groupées (Maven, npm, images Docker, actions GitHub). Les versions majeures
sont exclues, sauf pour les actions GitHub. Réglages : [`.github/dependabot.yml`](../../.github/dependabot.yml).
