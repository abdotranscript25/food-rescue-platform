# Monitoring : Prometheus, Loki, Alloy, Grafana (SCRUM-75, SCRUM-38)

Objectif : une vue unique dans Grafana sur les métriques (Prometheus), les logs (Loki) et les flux réseau (Hubble).

Fichiers : `deploy/k8s/monitoring/` (valeurs Helm, droits), `deploy/k8s/security/network-policies/monitoring.yaml`
et `cilium-monitoring.yaml` (règles réseau), `deploy/k8s/namespaces.yaml` (namespaces `monitoring` et
`monitoring-collecte`).

## 1. Architecture

| Composant | Namespace | Nœud | Rôle |
|---|---|---|---|
| Prometheus (+ kube-state-metrics) | `monitoring` | k3s-1 (`foodrescue/role=infra`) | métriques : Actuator des services (sauf eureka-server, sans Actuator), RabbitMQ, kubelet / cAdvisor, Hubble, état des objets Kubernetes |
| Loki (un seul pod, disque local) | `monitoring` | k3s-1 | stockage des logs, rétention 72 h |
| Alloy (DaemonSet) | `monitoring-collecte` | chaque nœud | lit `/var/log/pods` du nœud, masque les secrets, envoie à Loki |
| Grafana | `monitoring` | k3s-1 | tableaux de bord, alertes (section 5 bis), sources Prometheus et Loki déclarées dans les valeurs Helm |

Versions figées (chart Helm et image par empreinte) :

| Chart | Dépôt Helm | Version du chart | Application |
|---|---|---|---|
| `prometheus` | `https://prometheus-community.github.io/helm-charts` | 31.3.1 | Prometheus v3.17.0, kube-state-metrics v2.21.0 |
| `loki` | `https://grafana-community.github.io/helm-charts` | 22.5.0 | Loki 3.7.11 |
| `alloy` | `https://grafana.github.io/helm-charts` | 1.17.0 | Alloy v1.23.0 |
| `grafana` | `https://grafana-community.github.io/helm-charts` | 15.5.0 | Grafana 13.4.0 (distroless) |

Les charts `loki` et `grafana` ont quitté le dépôt `grafana/helm-charts` (versions marquées obsolètes) pour
`grafana-community`. Promtail est en fin de vie : Alloy le remplace.

Pas de node-exporter : il exige `hostNetwork`, `hostPID` et `hostPath`. CPU et mémoire des conteneurs viennent de
cAdvisor (intégré au kubelet).

## 2. Sécurité (revue « attaquant »)

| Risque | Mesure |
|---|---|
| L'agent de logs monte le disque des nœuds | Isolé dans `monitoring-collecte` (« privileged », seul niveau qui autorise `hostPath`) ; montage de `/var/log` en lecture seule, système de fichiers en lecture seule, aucune capacité Linux, pas d'élévation, ni `hostNetwork` ni `hostPID`. Aucun compte OPS ni Argo CD n'a de droit dans ce namespace. Le reste du monitoring est en « restricted » |
| Lecture des Secrets du cluster | Droits des charts remplacés par `deploy/k8s/monitoring/rbac.yaml` : Alloy ne lit que pods, namespaces et nœuds (le chart donnait tous les Secrets et ConfigMaps) ; kube-state-metrics sans les collecteurs `secrets` et `configmaps` ; Grafana sans aucun droit ni jeton |
| `nodes/proxy` = exec dans les pods par le kubelet | Jamais accordé : le kubelet est interrogé en direct sur 10250 (`nodes/metrics` seulement) |
| Secrets dans les logs | Masqués par Alloy **avant** l'envoi : JWT, `Bearer`, cookie `jwt`, `password` / `secret` / `token`, `PASSWORD '...'` (SQL), clés Stripe, adresses e-mail. PostgreSQL ne journalise pas les requêtes (`log_statement` par défaut) |
| Exposition réseau | Services ClusterIP uniquement (politique d'admission étendue à `monitoring` et `monitoring-collecte`), accès par port-forward ; refus par défaut dans les deux namespaces ; aucune sortie vers Internet |
| Prometheus joint les ports des services | Risque accepté au niveau L4 (routes métier protégées par JWT) ; pour offer-service, règle L7 limitée à `GET /actuator/prometheus` |
| Images modifiées en amont | Images figées par empreinte, versions de chart figées, empreinte des paquets de chart notée dans chaque fichier de valeurs |

## 3. Installation (administrateur du cluster, sur k3s-1)

Prérequis : `helm` sur k3s-1, dépôt à jour (`cd ~/frp-main && git pull`), garde `src_valid_mark` installée sur
les 3 nœuds (`infra/scripts/install-garde-tailscale.sh`).

### 3.0 Place disponible sur k3s-1 et plugin RabbitMQ (lecture seule)
La pile ajoute environ 1 Gi de mémoire réservée (3 Gi au maximum) et 18 Gi de disque (Prometheus 8 Gi, Loki 10 Gi)
sur k3s-1, qui porte déjà le control plane, PostgreSQL, RabbitMQ et Argo CD.
```bash
kubectl describe node k3s-1 | grep -A8 "Allocated resources"
df -h /var/lib/rancher/k3s/storage            # disque de local-path
kubectl -n foodrescue-infra exec rabbitmq-0 -c rabbitmq -- rabbitmq-plugins list -e | grep prometheus   # [E*] rabbitmq_prometheus
```

### 3.1 Vérifier que Hubble expose ses métriques (lecture seule)
`infra/cilium/values.yaml` active déjà `hubble.metrics` (dns, drop, tcp, flow, port-distribution, icmp, http).
Vérifier que la release installée les applique bien :
```bash
helm get values cilium -n kube-system | grep -A10 metrics
kubectl -n kube-system get svc hubble-metrics
kubectl -n kube-system get endpointslices -l kubernetes.io/service-name=hubble-metrics
```
Si le Service n'existe pas, il faut un `helm upgrade` de Cilium : c'est une intervention sur le réseau du cluster, à
décider à part (ne pas la faire dans la foulée).

### 3.2 Namespaces, droits, règles réseau
```bash
kubectl apply -f deploy/k8s/namespaces.yaml
kubectl apply -f deploy/k8s/security/policies/services-internes.yaml
kubectl apply -f deploy/k8s/monitoring/rbac.yaml
kubectl apply -f deploy/k8s/security/network-policies/cilium-monitoring.yaml
kubectl apply -f deploy/k8s/security/network-policies/monitoring.yaml
# entrées côté applications (Prometheus -> Actuator, RabbitMQ 15692, règle L7 d'offer-service)
kubectl apply -f deploy/k8s/security/network-policies/foodrescue-infra.yaml
kubectl apply -f deploy/k8s/security/network-policies/cilium-offer-service-http.yaml
kubectl apply -f deploy/k8s/security/network-policies/foodrescue-app.yaml
```

### 3.3 Mot de passe administrateur de Grafana (hors Git)
Saisi sans écho, jamais dans l'historique du shell ni dans un fichier :
```bash
read -rs -p "Mot de passe admin Grafana : " MDP; echo
kubectl -n monitoring create secret generic grafana-admin \
  --from-literal=admin-user=admin --from-file=admin-password=<(printf '%s' "$MDP")
unset MDP
```

### 3.4 Charts Helm
```bash
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm repo add grafana-community https://grafana-community.github.io/helm-charts
helm repo add grafana https://grafana.github.io/helm-charts
helm repo update

# Contrôle d'intégrité des paquets : comparer avec l'empreinte notée en tête de chaque fichier de valeurs
mkdir -p /tmp/charts && cd /tmp/charts
helm pull prometheus-community/prometheus --version 31.3.1
helm pull grafana-community/loki --version 22.5.0
helm pull grafana/alloy --version 1.17.0
helm pull grafana-community/grafana --version 15.5.0
sha256sum *.tgz
cd ~/frp-main

# Validation sans rien créer : le serveur applique Pod Security et la politique d'admission
D=deploy/k8s/monitoring
helm template prometheus prometheus-community/prometheus --version 31.3.1 -n monitoring -f $D/prometheus-values.yaml | kubectl apply --dry-run=server -n monitoring -f -
helm template loki grafana-community/loki --version 22.5.0 -n monitoring -f $D/loki-values.yaml | kubectl apply --dry-run=server -n monitoring -f -
helm template alloy grafana/alloy --version 1.17.0 -n monitoring-collecte -f $D/alloy-values.yaml | kubectl apply --dry-run=server -n monitoring-collecte -f -
helm template grafana grafana-community/grafana --version 15.5.0 -n monitoring -f $D/grafana-values.yaml | kubectl apply --dry-run=server -n monitoring -f -
```
Attendu : aucune erreur ni avertissement Pod Security, sauf pour Alloy (`monitoring-collecte` avertit en
« restricted » par choix, pour garder la trace du `hostPath`).

Installation (même ordre) :
```bash
helm upgrade --install prometheus prometheus-community/prometheus --version 31.3.1 -n monitoring -f $D/prometheus-values.yaml
helm upgrade --install loki grafana-community/loki --version 22.5.0 -n monitoring -f $D/loki-values.yaml
helm upgrade --install alloy grafana/alloy --version 1.17.0 -n monitoring-collecte -f $D/alloy-values.yaml
helm upgrade --install grafana grafana-community/grafana --version 15.5.0 -n monitoring -f $D/grafana-values.yaml

kubectl -n monitoring get pods -o wide
kubectl -n monitoring-collecte get pods -o wide      # un pod Alloy par nœud
```

### 3.5 Accès
```bash
kubectl -n monitoring port-forward svc/grafana 3000:80          # http://127.0.0.1:3000 (admin)
kubectl -n monitoring port-forward svc/prometheus-server 9090:80 # Status > Targets : toutes les cibles UP
```
Depuis le PC, passer par un tunnel SSH vers k3s-1 (`ssh -N -L 3000:127.0.0.1:3000 mounir@<IP locale de k3s-1>`).

## 4. Tests de refus (à joindre au ticket)

Les sous-ressources se testent avec `--subresource` : `kubectl auth can-i get nodes/proxy` est lu comme « lire le
nœud nommé proxy » et répond `yes` dès que le compte peut lire les nœuds (faux positif).

```bash
P=system:serviceaccount:monitoring:prometheus-server
K=system:serviceaccount:monitoring:prometheus-kube-state-metrics
A=system:serviceaccount:monitoring-collecte:alloy
for sa in $P $K $A; do
  echo "== $sa"
  kubectl auth can-i list secrets -A --as=$sa           # no
  kubectl auth can-i list configmaps -A --as=$sa        # no
  kubectl auth can-i get nodes --subresource=proxy --as=$sa      # no
  kubectl auth can-i create pods --subresource=exec -A --as=$sa  # no
  kubectl auth can-i get pods --subresource=log -A --as=$sa      # no
done
# Les comptes OPS limités n'ont aucun droit dans le monitoring
kubectl auth can-i create pods -n monitoring-collecte --as=system:serviceaccount:foodrescue-access:ops-hiba   # no
kubectl auth can-i get secrets -n monitoring --as=system:serviceaccount:foodrescue-access:ops-malak           # no
# Pod Security : un pod root est refusé dans monitoring
kubectl -n monitoring run test-root --image=busybox:1.37 --dry-run=server -- sleep 1                          # refusé
# Politique d'admission : pas de NodePort
kubectl -n monitoring create service nodeport test --tcp=80 --dry-run=server                                  # refusé
```

## 5. Preuves des critères d'acceptation

Ce qui peut être validé **avant** le déploiement des microservices (SCRUM-37) : collecte des logs de
`foodrescue-infra` et `kube-system`, masquage, métriques Hubble et flux bloqués.

**Logs consultables et filtrables** : Grafana > Explore > Loki, par exemple
`{namespace="foodrescue-infra", app="rabbitmq"}` ou, après SCRUM-37, `{namespace="foodrescue-app", app="auth-service"}`.

**Erreur provoquée retrouvée dans les logs** :
```bash
kubectl -n foodrescue-infra exec sts/postgres -- psql -U postgres -d base_inexistante -c 'select 1'
```
Puis dans Loki : `{namespace="foodrescue-infra"} |= "base_inexistante"` (ligne `FATAL: database ... does not
exist`). Après SCRUM-37 : une requête invalide sur l'API (ex. connexion avec un corps JSON mal formé) et recherche
de l'exception dans `{namespace="foodrescue-app"}`.

**Flux bloqué visible dans le tableau de bord** :
```bash
kubectl apply -f deploy/k8s/security/network-policies/test-blocage-hubble.yaml
```
Tableau de bord « Food Rescue - vue d'ensemble », panneau « Flux réseau bloqués » : courbe `POLICY_DENIED`. Nettoyage :
`kubectl delete namespace netpol-test`.

**Aucun secret dans les logs collectés** : écrire de FAUSSES valeurs dans un log, puis vérifier qu'elles arrivent
masquées.
```bash
kubectl -n foodrescue-infra run test-masquage --rm -i --restart=Never --image=busybox:1.37 -- \
  sh -c 'echo "Authorization: Bearer abcdefgh12345678 password=FauxSecret jwt=eyJhbGciOiJub25lIn0.eyJzdWIiOiJ0ZXN0In0.faux client@example.com"; sleep 30'
```
Dans Loki : `{pod="test-masquage"}` doit afficher `Bearer *** password=*** jwt=*** ***@***`. Contrôle global sur 24 h
(aucun résultat attendu) : `{namespace=~"foodrescue-.*"} |~ "eyJ[A-Za-z0-9_-]{10,}\\.|sk_(test|live)_|whsec_"`.

**Pas de lignes en double** : Alloy crée une cible par port de conteneur (RabbitMQ en a deux). Comparer le nombre de
lignes sur 10 minutes :
```bash
kubectl -n foodrescue-infra logs rabbitmq-0 -c rabbitmq --since=10m | wc -l
```
et, dans Grafana (Explore, requête « instant ») : `sum(count_over_time({pod="rabbitmq-0"}[10m]))`. Les deux nombres
doivent être proches ; le double indique des doublons.

## 5 bis. Alertes (SCRUM-38)

Règles déclarées dans `deploy/k8s/monitoring/grafana-values.yaml` (bloc `alerting`), dossier « Food Rescue ». Elles
se lisent dans Grafana > **Alerting > Alert rules** et dans le panneau « Alertes en cours » du tableau de bord.

| Alerte | Condition | Délai | Gravité |
|---|---|---|---|
| Service sans pod prêt | un Deployment de `foodrescue-*` a 0 pod prêt (kube-state-metrics) | 5 min | critique |
| PostgreSQL ou RabbitMQ indisponible | StatefulSet de `foodrescue-infra` sans pod prêt | 2 min | critique |
| Redémarrages répétés | plus de 2 redémarrages d'un conteneur en 15 min | immédiat | avertissement |
| Mémoire d'un nœud saturée | condition `MemoryPressure` du kubelet | 2 min | critique |
| Erreurs HTTP 5xx | plus de 0,1 erreur 5xx/s (6/min) pour un service | 5 min | avertissement |
| PostgreSQL refuse des connexions | « remaining connection slots » dans les logs (incident SCRUM-62) | immédiat | critique |
| Messages RabbitMQ non traités | plus de 100 messages prêts | 10 min | avertissement |
| Aucune sauvegarde PostgreSQL réussie depuis 26 h | dernière réussite du CronJob `postgres-backup` (SCRUM-74) il y a plus de 26 h : sauvegarde ratée ou non lancée | immédiat | critique |

Choix et limites :
- **Pas de notification** (mail, Slack, webhook) : Grafana n'a aucune sortie vers Internet et le compte mail du
  cluster est fictif. L'alerte est visible dans Grafana uniquement ; un canal pourra être ajouté plus tard avec une
  règle réseau de sortie dédiée et l'adresse du canal dans un Secret.
- L'état « Service sans pod prêt » vient de kube-state-metrics : il reste juste quand un pod disparaît (nœud arrêté),
  alors que `up{}` n'a plus de série et ne déclencherait rien.
- Pas d'alerte « nœud NotReady » (k3s-2 est arrêté durablement, elle resterait active) ; pas d'exportateur PostgreSQL,
  d'où la détection de la saturation par les logs.
- Les textes d'alerte ne contiennent ni valeur ni ligne de log : aucune donnée personnelle dans une alerte.
- Grafana n'a pas de disque : l'historique des états d'alerte est perdu au redémarrage du pod (les règles, elles,
  sont recréées depuis les valeurs Helm).

Mise en place (administrateur du cluster, sur k3s-1) : même commande `helm upgrade --install grafana` qu'en section 3.4,
précédée de la validation `helm template ... | kubectl apply --dry-run=server`. Vérifier ensuite :
```bash
kubectl -n monitoring rollout status deploy/grafana
kubectl -n monitoring logs deploy/grafana | grep -i -E "provision.*alert|alerting.*error" | tail -5
```
Grafana > Alerting > Alert rules : 8 règles dans le dossier « Food Rescue », toutes « Normal ».

**Test d'une alerte, sans toucher aux applications** : écrire dans un log la phrase de l'incident SCRUM-62.
```bash
kubectl -n foodrescue-infra run test-alerte --rm -i --restart=Never --image=busybox:1.37 -- \
  sh -c 'echo "TEST SCRUM-38 FATAL: remaining connection slots are reserved (faux message)"; sleep 90'
```
Attendu : en 1 à 2 minutes, l'alerte « PostgreSQL refuse des connexions » passe **Firing** (Alerting > Alert rules et
panneau « Alertes en cours »). Elle revient à **Normal** environ 5 minutes plus tard, quand la ligne sort de la fenêtre
de 5 minutes. Capture des deux états à joindre au ticket.

## 6. Dépannage

| Symptôme | Vérification | Cause probable |
|---|---|---|
| Cible `DOWN` dans Prometheus (`context deadline exceeded`) | `hubble observe --from-pod monitoring/<pod prometheus> --verdict DROPPED` | règle réseau manquante (côté monitoring ou côté cible) |
| Cible Hubble absente | `kubectl -n kube-system get svc hubble-metrics` | métriques Hubble non appliquées à la release Cilium (section 3.1) |
| Aucun log dans Loki | `kubectl -n monitoring-collecte logs ds/alloy` | Loki injoignable (règle `alloy-sortie-loki`) ou pod Alloy refusé par Pod Security |
| Pod Prometheus ou Loki en `Pending` | `kubectl -n monitoring describe pod ...` | nœud `foodrescue/role=infra` absent ou disque local-path plein |
| Grafana : « Datasource not found » | `kubectl -n monitoring logs deploy/grafana` | Service Prometheus ou Loki absent ; règle `grafana-sortie-sources` |

Procédure de diagnostic par alerte (lecture seule d'abord ; toute correction passe par Git) :

| Alerte | Première vérification | Ensuite |
|---|---|---|
| Service sans pod prêt | `kubectl -n foodrescue-app get pods -o wide` puis `describe pod` (événements) | `Pending` : nœud `foodrescue/role=app` absent ou ressources insuffisantes (`kubectl get nodes`) ; `CrashLoopBackOff` : logs du pod (`--previous`) ; sonde de démarrage en échec : contention CPU après le retour d'un nœud, attendre |
| PostgreSQL ou RabbitMQ indisponible | `kubectl -n foodrescue-infra get pods -o wide`, `describe pod` | disque local-path de k3s-1 plein, k3s-1 arrêté ; logs `kubectl -n foodrescue-infra logs sts/postgres` |
| Redémarrages répétés | `kubectl -n <ns> logs <pod> --previous` | `OOMKilled` (`describe pod`, raison du dernier arrêt) : limite mémoire ; erreur de connexion à la base : voir alerte PostgreSQL |
| Mémoire d'un nœud saturée | `kubectl describe node <nœud>` (Conditions, Allocated resources) ; panneau « Mémoire par pod » | 11 JVM + WAF sur k3s-3 : répartir quand k3s-2 revient (`rollout restart`) |
| Erreurs HTTP 5xx | panneau « Erreurs HTTP 5xx » puis Loki `{namespace="foodrescue-app", app="<service>"} \|~ "(?i)exception"` | service appelé indisponible (Eureka, Feign), base refusée, Stripe injoignable |
| PostgreSQL refuse des connexions | `docs/ops/postgres-rabbitmq.md`, section « Connexions saturées après la perte d'un nœud applicatif » | `pg_terminate_backend` ciblé sur les IP d'anciens pods |
| Messages RabbitMQ non traités | panneau « RabbitMQ : messages en attente » ; `kubectl -n foodrescue-app get pods` (notification-service) | consommateur arrêté ou en erreur : logs de notification-service |
| Aucune sauvegarde PostgreSQL réussie depuis 26 h | `kubectl -n foodrescue-infra get cronjob postgres-backup` (LAST SCHEDULE), `get jobs`, logs du dernier Job | cluster éteint à 02:00, Job en échec : `docs/ops/sauvegarde-restauration.md` |

## 7. Désinstallation
```bash
helm uninstall grafana loki prometheus -n monitoring
helm uninstall alloy -n monitoring-collecte
kubectl delete -f deploy/k8s/monitoring/rbac.yaml
kubectl -n monitoring delete pvc --all     # supprime les métriques et les logs stockés
```
