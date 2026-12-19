# SCRUM-60 — Promotion de Food Rescue en recette

Argo CD suit main dans le dépôt officiel. Le projet limite les ressources aux Deployments, Services, ConfigMaps et PVC de foodrescue-app. L’infrastructure, les Secrets et le routage WAF restent gérés séparément. Aucun Ingress de revue ne fait partie de cette livraison.

Ne pas créer l’Application avant la fusion de la première recette. Le chemin deploy/k8s/apps/recette est volontairement absent avant cette étape. Ne jamais cibler base ou review directement.

## Préparer la PR de promotion

Depuis la racine du dépôt sous Bash avec Node 20+ et kubectl, commencer par créer un modèle hors Git.

```bash
set -eu
work=$(mktemp -d)
npm install --prefix "$work" --ignore-scripts --no-audit --no-fund js-yaml@4.3.2
export NODE_PATH="$work/node_modules"
node infra/scripts/check-promotion.cjs
node infra/scripts/promote-apps.cjs --template > "$work/release.json"
echo "$work/release.json"
```

Avec Abdelhamid, vérifier le SHA source, les contrôles CI et les digests publiés sur Docker Hub. Documenter dans la PR les liens des builds et la provenance du frontend. Le script vérifie la syntaxe, sans interroger le registre. Remplir le fichier affiché avec les 11 références docker.io/abdo202/nom@sha256 suivies de deux-points et des 64 chiffres hexadécimaux. Utiliser discovery-service pour eureka-server. Confirmer le dépôt frontend, son port 8080, son UID 10001 et son origine HTTPS au build. Renseigner origin avec l’origine HTTPS du WAF sans barre finale et smtp avec le DNS du serveur de test. Aucun identifiant dans ce fichier.

Dans le même terminal, sur une branche de promotion propre, générer ou remplacer le fichier de recette. Examiner aussi les fichiers non suivis lors de la première génération.

```bash
node infra/scripts/promote-apps.cjs "$work/release.json"
kubectl kustomize deploy/k8s/apps/recette > "$work/recette.yaml"
node infra/scripts/check-promotion.cjs "$work/release.json" "$work/recette.yaml"
kubectl kustomize deploy/k8s/argocd/manual > "$work/manual.yaml"
kubectl kustomize deploy/k8s/argocd/auto > "$work/auto.yaml"
git status --short
```

Attendre 33 objets, dont 11 applications à une réplique. Faire vérifier sur le cluster les droits, les 8 Secrets runtime, les nœuds étiquetés foodrescue/role=app, PostgreSQL, RabbitMQ, le stockage local et les règles réseau. Utiliser Stripe en mode test. Valider avant fusion avec un compte autorisé.

```bash
kubectl apply --dry-run=server -f "$work/recette.yaml"
```

Soumettre le kustomization.yaml généré dans une PR dédiée. Le rendu temporaire ne doit pas être ajouté au dépôt.

## Première synchronisation

Faire confirmer par l’administrateur l’installation d’Argo CD dans argocd, son accès en lecture au dépôt et les permissions du contrôleur. Le kubeconfig applicatif ne suffit pas nécessairement. Après fusion de la recette sur main, un opérateur autorisé peut exécuter les commandes suivantes avec les contextes Kubernetes et Argo CD du cluster de recette.

```bash
kubectl apply -f deploy/k8s/argocd/project.yaml
kubectl apply -k deploy/k8s/argocd/manual
argocd app get foodrescue-app --refresh
argocd app diff foodrescue-app
```

Un diff avant la première synchronisation est attendu. Vérifier la révision et les ressources avant de continuer.

```bash
argocd app sync foodrescue-app
argocd app wait foodrescue-app --sync --health --timeout 600
kubectl -n foodrescue-app get deployments,pods,pvc
```

Conserver le SHA synchronisé et les états Healthy et Synced. Tester les parcours métier et la persistance. Après validation, activer la synchronisation automatique avec `kubectl apply -k deploy/k8s/argocd/auto`. Vérifier la politique effective avec `argocd app get foodrescue-app`. Cette commande de bootstrap reste distincte de la synchronisation des applications. Les changements de main qui modifient le rendu, y compris dans base, seront alors appliqués automatiquement. La correction de dérive est active, le prune est désactivé. Protéger product-uploads et vérifier la sauvegarde et la rétention du volume.

## Routage de recette par Traefik interne

Le manifeste `deploy/k8s/edge/ingress-recette.yaml` est géré séparément par l’équipe OPS dans `foodrescue-app`. Les 33 objets de l’Application Argo CD restent inchangés. Ne pas appliquer l’Ingress de `review`. Vérifier que la classe `traefik-internal` est installée et que le WAF transmet l’hôte `k3s-3.tail917879.ts.net`. Si l’origine change, mettre à jour aussi cet Ingress dans la PR de promotion.

Avant la mise en service, vérifier si un Ingress du même nom existe déjà et coordonner sa gestion avec SCRUM-58. Valider sans déployer avec `kubectl apply --dry-run=server -n foodrescue-app -f deploy/k8s/edge/ingress-recette.yaml`. Une fois les Services disponibles et le routage approuvé, l’opérateur autorisé applique ce fichier avec `kubectl apply -n foodrescue-app -f deploy/k8s/edge/ingress-recette.yaml`. Depuis le réseau Tailscale, vérifier que `/api` rejoint api-gateway et que `/` rejoint frontend sur le domaine HTTPS de recette.

## Retour arrière via Git

À partir de la deuxième version, ouvrir une branche depuis main et exécuter `git revert <SHA_DU_COMMIT_DE_PROMOTION>` pour une promotion squashée. Contrôler le rendu avec les références précédentes, vérifier la compatibilité des migrations puis faire relire et fusionner la PR. En mode manuel, synchroniser à nouveau. Dans les deux modes, vérifier Healthy, Synced, les digests précédents et la persistance. Conserver la preuve pour SCRUM-61. Le revert ne restaure ni la base ni les médias. Ne pas annuler la première promotion en effaçant le dossier de recette.
