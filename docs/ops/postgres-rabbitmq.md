# PostgreSQL et RabbitMQ sur le cluster (SCRUM-62)

## Architecture
| Composant | Détail |
|---|---|
| Namespace | `foodrescue-infra` |
| Placement | nœud étiqueté `foodrescue/role=infra` (k3s-1) |
| PostgreSQL | 1 instance (`postgres:16.6`), StatefulSet, volume 10 Gi. Les 7 bases et 7 utilisateurs dédiés sont créés par un Job (`postgres-init-job.yaml`) |
| RabbitMQ | 1 instance (`rabbitmq:3.13-management`), StatefulSet, volume 2 Gi |
| Stockage | StorageClass `local-path` (disque de k3s-1) : si k3s-1 est perdu, les données le sont aussi, d'où la sauvegarde (SCRUM-74) |
| Adresses internes | `postgres.foodrescue-infra.svc.cluster.local:5432`, `rabbitmq.foodrescue-infra.svc.cluster.local:5672` |

| Base | Utilisateur |
|---|---|
| foodrescue_offers | svc_offers |
| foodrescue_reservations | svc_reservations |
| foodrescue_auth | svc_auth |
| foodrescue_users | svc_users |
| foodrescue_products | svc_products |
| foodrescue_payments | svc_payments |
| foodrescue_deliveries | svc_deliveries |

Les mots de passe sont générés aléatoirement par `infra/scripts/create-infra-secrets.sh` et stockés dans les Secrets
`postgres-credentials` et `rabbitmq-credentials`. Ils ne sont jamais écrits dans Git
(modèle sans valeurs : `deploy/k8s/infra/secrets.example.yaml`).

## Déploiement
```bash
kubectl apply -f deploy/k8s/namespaces.yaml
./infra/scripts/create-infra-secrets.sh
kubectl apply -f deploy/k8s/infra/postgres/postgres.yaml
kubectl apply -f deploy/k8s/infra/rabbitmq/rabbitmq.yaml
kubectl -n foodrescue-infra wait --for=condition=Ready pod/postgres-0 --timeout=600s
kubectl apply -f deploy/k8s/infra/postgres/postgres-init-job.yaml
kubectl -n foodrescue-infra wait --for=condition=complete job/postgres-init-databases --timeout=300s
kubectl -n foodrescue-infra get pods,pvc,svc
```
Résultat attendu : `postgres-0` et `rabbitmq-0` en `Running` (1/1), deux PVC `Bound`, le Job `postgres-init-databases` terminé (`Completed`).
Le Job est idempotent : on peut le relancer (`kubectl -n foodrescue-infra delete job postgres-init-databases`, puis `apply`).

## Vérifications
```bash
# Les 7 bases et utilisateurs
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c '\l'
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c '\du'

# RabbitMQ
kubectl -n foodrescue-infra exec rabbitmq-0 -- rabbitmq-diagnostics -q check_running
kubectl -n foodrescue-infra exec rabbitmq-0 -- rabbitmqctl list_users
```

## Test de persistance (redémarrage)
```bash
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers \
  -c "CREATE TABLE test_persistance(id int, note text); INSERT INTO test_persistance VALUES (1, 'avant redemarrage');"
kubectl -n foodrescue-infra delete pod postgres-0
kubectl -n foodrescue-infra wait --for=condition=Ready pod/postgres-0 --timeout=180s
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers -c "SELECT * FROM test_persistance;"
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -d foodrescue_offers -c "DROP TABLE test_persistance;"
```
Résultat attendu : la ligne `avant redemarrage` est toujours là après la recréation du pod.

## Récupérer un mot de passe pour un microservice
Les microservices (SCRUM-37) lisent leurs identifiants dans un Secret de `foodrescue-app`, à créer avec les valeurs
de `postgres-credentials`. Lecture d'une valeur, sans l'écrire dans un fichier :
```bash
kubectl -n foodrescue-infra get secret postgres-credentials -o jsonpath='{.data.PASSWORD_OFFERS}' | base64 -d
```

## Accès à l'interface de gestion de RabbitMQ
```bash
kubectl -n foodrescue-infra port-forward svc/rabbitmq 15672:15672
```
Puis un tunnel SSH vers la VM et http://localhost:15672. Le port n'est pas exposé en dehors du cluster.

## Points d'attention
- **AppArmor** : sur k3s-1 (Ubuntu), le profil par défaut `cri-containerd.apparmor.d` refuse les signaux que PostgreSQL envoie
  à ses propres processus. Symptôme : `FATAL: could not signal for checkpoint: Permission denied`, pod en `CrashLoopBackOff`.
  Preuve côté noyau : `sudo dmesg | grep -i 'apparmor="DENIED"'` affiche `operation="signal" comm="postgres"`.
  Correction : `appArmorProfile: Unconfined` limité au pod PostgreSQL (les autres protections restent).
- AppArmor bloque aussi RabbitMQ (`comm="inet_gethost" signal=usr1`) : même exception `Unconfined` pour son pod.
- **fsGroup** : Kubernetes ajoute les droits du groupe 999 à tout le volume à chaque montage. RabbitMQ refuse alors son
  fichier `.erlang.cookie` (`must be accessible by owner only`) et PostgreSQL son dossier de données.
  Correction : `fsGroupChangePolicy: OnRootMismatch` sur les deux pods.
- Les bases sont créées par un Job, une fois le serveur démarré : le Job est idempotent et peut être relancé.
- Pour repartir de zéro : supprimer le StatefulSet et son PVC (`kubectl -n foodrescue-infra delete statefulset postgres`,
  `kubectl -n foodrescue-infra delete pvc data-postgres-0`) : les données sont perdues.
- Modifier un mot de passe dans le Secret ne change pas celui déjà enregistré dans PostgreSQL.
- La restauration depuis une sauvegarde est traitée dans SCRUM-74.
- À faire ensuite : NetworkPolicies en default deny (seul `foodrescue-app` peut joindre PostgreSQL et RabbitMQ),
  Secrets chiffrés (Sealed Secrets ou SOPS, en coordination avec Malak).

## Connexions saturées après la perte d'un nœud applicatif

**Symptôme** : des microservices redémarrent en boucle (`CrashLoopBackOff`) avec
`remaining connection slots are reserved for roles with the SUPERUSER attribute`.

**Cause** (incident du 20/12/2026) : k3s-3 s'est arrêtée brutalement. Ses pods ont disparu sans fermer leurs connexions,
et PostgreSQL les a gardées : 7 anciens pods x 10 connexions (pool Hikari par défaut) = 70 connexions mortes,
plus 27 vivantes et 3 places réservées au super-utilisateur = 100 = `max_connections`. Les services qui redémarraient
ne trouvaient plus de place.

**Prévention** :
- PostgreSQL : `tcp_keepalives_idle=60`, `tcp_keepalives_interval=10`, `tcp_keepalives_count=6` et
  `tcp_user_timeout=120000` (arguments du conteneur dans `postgres.yaml`). Une connexion morte est fermée en ~2 min
  au lieu de ~2 h (réglage Linux par défaut).
- Microservices : `SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE: "5"` dans les 7 ConfigMaps (`deploy/k8s/apps/base/`) :
  35 connexions au lieu de 70, de la marge pour une mise à jour progressive.

**Diagnostic** (lecture seule) :
```bash
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c "show max_connections" \
  -c "select usename, client_addr, state, count(*), min(backend_start) as oldest from pg_stat_activity where usename like 'svc_%' group by 1,2,3 order by 1,5"
kubectl -n foodrescue-app get pods -o wide
```
Une IP `client_addr` qui n'appartient à aucun pod actuel = connexions d'un ancien pod.

**Correction sans redémarrer PostgreSQL** : fermer seulement les connexions des IP mortes, puis supprimer les pods en
`CrashLoopBackOff` pour qu'ils redémarrent aussitôt.
```bash
kubectl -n foodrescue-infra exec postgres-0 -- psql -U postgres -c "select usename, client_addr, pg_terminate_backend(pid) from pg_stat_activity where usename like 'svc_%' and state = 'idle' and client_addr in ('<ip-morte-1>','<ip-morte-2>')"
kubectl -n foodrescue-app delete pod <pod-en-crashloop>
```

**Mise en place de la prévention** (dans cet ordre) :
1. PostgreSQL, appliqué à la main depuis k3s-1 (hors Argo CD). Le pod `postgres-0` redémarre (~30 s de coupure pour
   tous les services, qui se reconnectent seuls) : prévenir l'équipe avant.
   ```bash
   kubectl apply -f deploy/k8s/infra/postgres/postgres.yaml
   kubectl -n foodrescue-infra rollout status statefulset/postgres
   kubectl -n foodrescue-infra exec postgres-0 -- psql -h 127.0.0.1 -U postgres -c "show tcp_keepalives_idle" -c "show tcp_user_timeout"
   ```
   Attendu : `60` et `2min`. Utiliser `-h 127.0.0.1` : par le socket Unix (sans `-h`), PostgreSQL affiche `0`
   car ces réglages ne concernent que les connexions TCP.
2. Microservices : synchronisation Argo CD. Les ConfigMaps changent mais **les pods gardent l'ancienne valeur** tant
   qu'ils ne sont pas recréés : redémarrer les 7 Deployments (action « Restart » d'Argo CD ou
   `kubectl -n foodrescue-app rollout restart deploy/<service>`), par vagues.
3. Vérifier avec le diagnostic ci-dessus : ~5 connexions par compte `svc_*`, ~35 au total.
