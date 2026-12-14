# Namespaces du cluster (SCRUM-35)

Les manifests sont dans `deploy/k8s/namespaces.yaml`.

| Namespace | Contenu |
|---|---|
| `foodrescue-infra` | PostgreSQL, RabbitMQ (nœud étiqueté `foodrescue/role=infra`) |
| `foodrescue-app` | microservices et frontend |
| `monitoring` | Prometheus, Grafana, Loki |

## Application
```bash
kubectl apply -f deploy/k8s/namespaces.yaml
kubectl get namespaces
```

## Suite prévue
Stockage persistant, PostgreSQL et RabbitMQ (SCRUM-62), sauvegarde (SCRUM-74), NetworkPolicies en default deny
dans `deploy/k8s/security/network-policies/`.
