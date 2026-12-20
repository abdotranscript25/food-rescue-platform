# Monitoring (SCRUM-75 / SCRUM-38)

Valeurs Helm et droits de la pile de monitoring. Installation, tests de refus et preuves : `docs/ops/monitoring.md`.

| Fichier | Contenu |
|---|---|
| `rbac.yaml` | droits en lecture de Prometheus et d'Alloy (sans Secrets ni `nodes/proxy`), appliqués avant les charts |
| `prometheus-values.yaml` | Prometheus + kube-state-metrics : cibles Actuator, RabbitMQ, kubelet / cAdvisor, Hubble |
| `loki-values.yaml` | Loki en un seul pod, disque local de k3s-1, rétention 72 h |
| `alloy-values.yaml` | agent de logs sur chaque nœud, masquage des secrets avant l'envoi |
| `grafana-values.yaml` | sources de données, tableau de bord « Food Rescue - vue d'ensemble » et 8 alertes (SCRUM-38) |

Ces composants ne sont pas gérés par Argo CD : ils demandent des droits sur tout le cluster (ClusterRole) et des
namespaces hors du projet `foodrescue-app`. L'administrateur du cluster les installe avec Helm, versions figées.
