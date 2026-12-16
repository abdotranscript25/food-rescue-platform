# Sauvegarde et restauration de PostgreSQL (SCRUM-74)

Complément de [postgres-rabbitmq.md](postgres-rabbitmq.md) (SCRUM-62). Toutes les commandes se lancent sur
k3s-1, depuis la racine du dépôt.

## 1. Fonctionnement

| Élément | Valeur |
|---|---|
| Fichier | `deploy/k8s/infra/postgres/backup-cronjob.yaml` |
| Planification | tous les jours à 02:00, heure du Maroc (`Africa/Casablanca`) |
| Rattrapage | si le cluster était éteint à 02:00, la sauvegarde part dans les 6 heures suivantes |
| Contenu | les 7 bases `foodrescue_*` (`pg_dump`, format custom) + les rôles **sans mot de passe** (`roles.sql`) + `SHA256SUMS` |
| Stockage | PVC `postgres-backups` (5 Gi, `local-path`, sur k3s-1), un dossier `AAAA-MM-JJ_HHMMSS` par sauvegarde |
| Conservation | environ 7 jours (variable `RETENTION_DAYS` : un dossier est supprimé lorsqu'il a plus de 7 jours complets, il reste donc présent 7 à 8 jours) |
| Historique des Jobs | 3 réussis, 3 échoués |

Un dossier n'apparaît sous son nom définitif qu'une fois la sauvegarde complète : un dossier `.en-cours-*`
correspond à une sauvegarde interrompue (supprimé automatiquement au passage suivant).

**Secrets** : aucun mot de passe de base n'est écrit dans les sauvegardes. Le mot de passe du super-utilisateur
est lu dans le Secret `postgres-credentials` au moment de l'exécution. Les sauvegardes contiennent en revanche
les données métier (dont les empreintes de mots de passe des utilisateurs de l'application) : elles ne doivent
**jamais** être ajoutées à Git (`backups/`, `sauvegardes-postgres/` et `*.dump` sont dans `.gitignore`) ni partagées.

**Limite** : le volume est sur le même disque que PostgreSQL. Il protège contre une erreur (base supprimée,
données corrompues) mais pas contre la perte de k3s-1. Copier régulièrement une sauvegarde hors de la VM (section 5).

## 2. Déploiement

Prérequis : PostgreSQL déployé et le Secret `postgres-credentials` présent (SCRUM-62).

```bash
kubectl apply -f deploy/k8s/infra/postgres/backup-cronjob.yaml
kubectl -n foodrescue-infra get cronjob postgres-backup
```

Le PVC reste `Pending` jusqu'à la première sauvegarde : `local-path` ne crée le volume qu'au premier pod qui l'utilise.

## 3. Lancer une sauvegarde à la main

```bash
kubectl -n foodrescue-infra create job --from=cronjob/postgres-backup postgres-backup-manuel
kubectl -n foodrescue-infra wait --for=condition=complete job/postgres-backup-manuel --timeout=600s
kubectl -n foodrescue-infra logs job/postgres-backup-manuel
kubectl -n foodrescue-infra delete job postgres-backup-manuel
```

Résultat attendu : une ligne `OK : foodrescue_... (taille)` par base, puis `Sauvegarde terminée : /backups/...`.

## 4. Restaurer une base

### 4.1 Ouvrir le pod d'administration

Ce pod est rangé dans `deploy/tools/`, hors des manifests permanents : il n'est jamais créé par un
`kubectl apply` sur `deploy/k8s/` ni par Argo CD, seulement à la demande.

```bash
kubectl apply -f deploy/tools/postgres-backup-shell.yaml
kubectl -n foodrescue-infra wait --for=condition=Ready pod/postgres-backup-shell --timeout=300s
kubectl -n foodrescue-infra exec postgres-backup-shell -- ls -1 /backups
```

### 4.2 Vérifier l'intégrité de la sauvegarde choisie

```bash
kubectl -n foodrescue-infra exec postgres-backup-shell -- \
  sh -c 'cd /backups/<DOSSIER> && sha256sum -c SHA256SUMS'
```

Toutes les lignes doivent finir par `OK`.

### 4.3 Restaurer

Cas 1 : **la base a été supprimée**. `--create` recrée la base avec son propriétaire et ses droits d'origine
(le rôle `svc_*` doit exister ; sinon relancer d'abord le Job `postgres-init-databases`).

```bash
kubectl -n foodrescue-infra exec postgres-backup-shell -- \
  pg_restore --create --dbname=postgres /backups/<DOSSIER>/foodrescue_offers.dump
```

Cas 2 : **la base existe mais son contenu est abîmé**. `--clean --if-exists` supprime puis recrée les objets
de la sauvegarde. Arrêter d'abord le microservice concerné (`replicas: 0`) pour qu'il n'écrive pas pendant la restauration.

```bash
kubectl -n foodrescue-infra exec postgres-backup-shell -- \
  pg_restore --clean --if-exists --dbname=foodrescue_offers /backups/<DOSSIER>/foodrescue_offers.dump
```

### 4.4 Fermer le pod d'administration

```bash
kubectl -n foodrescue-infra delete pod postgres-backup-shell
```

## 5. Copier une sauvegarde hors de la VM

Depuis k3s-1 (le pod d'administration doit être démarré) :

```bash
mkdir -p ~/sauvegardes-postgres
kubectl -n foodrescue-infra cp postgres-backup-shell:/backups/<DOSSIER> ~/sauvegardes-postgres/<DOSSIER>
chmod -R go-rwx ~/sauvegardes-postgres
```

Puis, depuis le PC, récupérer le dossier (`scp -r`) vers un emplacement **hors du dépôt Git** et non partagé.

## 6. Test de restauration (preuve SCRUM-74)

Test réalisé sur `foodrescue_offers` avec une table de test.

1. Créer une donnée de test :
   ```bash
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers \
     -c "CREATE TABLE test_sauvegarde (id int, texte text); INSERT INTO test_sauvegarde VALUES (1, 'avant suppression');"
   ```
2. Sauvegarder (section 3).
3. Supprimer la base :
   ```bash
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c "DROP DATABASE foodrescue_offers WITH (FORCE);"
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c '\l foodrescue_offers'
   ```
   La liste est vide : la base n'existe plus.
4. Restaurer (section 4, cas 1).
5. Vérifier :
   ```bash
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c '\l foodrescue_offers'
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers -c "SELECT * FROM test_sauvegarde;"
   ```
   Attendu : la base existe avec le propriétaire `svc_offers`, et la ligne `1 | avant suppression` est revenue.
6. Nettoyer :
   ```bash
   kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers -c "DROP TABLE test_sauvegarde;"
   kubectl -n foodrescue-infra delete pod postgres-backup-shell
   ```

## 7. Dépannage

| Symptôme | Commande | Cause probable |
|---|---|---|
| Aucun Job à 02:00 | `kubectl -n foodrescue-infra get cronjob postgres-backup` (colonne `LAST SCHEDULE`) | cluster éteint plus de 6 h après 02:00, CronJob suspendu |
| Job en échec | `kubectl -n foodrescue-infra logs job/<nom>` | PostgreSQL arrêté, Secret absent, volume plein |
| PVC `Pending` | `kubectl -n foodrescue-infra describe pvc postgres-backups` | normal avant la première sauvegarde |
| Volume plein | `kubectl -n foodrescue-infra exec postgres-backup-shell -- df -h /backups` | réduire `RETENTION_DAYS` ou agrandir le PVC |
| `pg_restore: error: role "svc_..." does not exist` | — | relancer le Job `postgres-init-databases` avant la restauration |
