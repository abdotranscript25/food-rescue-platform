# Résilience et retour arrière du déploiement (SCRUM-61)

Objectif : vérifier ce que l'utilisateur voit quand un pod est remplacé, pendant une mise à jour progressive et lors
d'un retour arrière, avec du trafic de test à travers le WAF. **Aucun engagement de haute disponibilité** : ce document
mesure le comportement actuel et en donne les limites.

Tests réalisés le 20/12/2026 sur la recette (`foodrescue-app`), service testé : offer-service.

## 1. Contexte

| Élément | Valeur |
|---|---|
| Replicas | 1 par service |
| Nœud applicatif | un seul disponible (k3s-3) ; k3s-2 arrêté |
| Stratégie de mise à jour | `RollingUpdate`, `maxSurge: 1`, `maxUnavailable: 0`, sauf **product-service** en `Recreate` (volume `product-uploads` en `ReadWriteOnce`, utilisable par un seul pod à la fois) |
| Sondes | `startupProbe`, `readinessProbe`, `livenessProbe` en TCP sur le port `http` |
| Chemin d'une requête | WAF (k3s-3, HTTPS) → api-gateway → offer-service, découvert par Eureka |
| Déploiement | Argo CD, synchronisation manuelle depuis `main` (`deploy/k8s/apps/recette`) |

## 2. Trafic de test

Depuis k3s-1 (membre du tailnet), une requête par seconde sur la liste publique des offres, à travers le WAF. Seuls
l'heure et le code HTTP sont gardés (aucune donnée sensible) :
```bash
URL=https://k3s-3.<tailnet>.ts.net/api/offers
while true; do printf '%s %s\n' "$(date +%T)" "$(curl -s -o /dev/null -m 5 -w '%{http_code}' $URL)"; sleep 1; done | tee ~/scrum61.log
```
Durée de la coupure : première et dernière ligne en erreur, puis nombre de lignes en erreur :
```bash
grep -v ' 200$' ~/scrum61.log | head -1; grep -v ' 200$' ~/scrum61.log | tail -1; grep -vc ' 200$' ~/scrum61.log
```
Une requête prend environ 3 secondes à travers le WAF : la mesure est précise à quelques secondes près.

## 3. Test 1 : remplacement d'un pod

```bash
date +%T; kubectl -n foodrescue-app delete pod -l app.kubernetes.io/name=offer-service --wait=false
kubectl -n foodrescue-app get pods -l app.kubernetes.io/name=offer-service -w
```
Le Deployment recrée le pod seul ; Git ne change pas et Argo CD reste Synced.

| Heure | Événement | Codes vus |
|---|---|---|
| 20:39:13 | suppression du pod | `200` avant |
| 20:39:14 → 20:39:17 | ancien pod en arrêt | `503`, `000` |
| 20:39:24 → 20:39:54 | la gateway appelle encore l'adresse de l'ancien pod (attente de 5 s à chaque requête) | `500` |
| ≈ 20:39:44 | nouveau pod prêt (`1/1` en 31 s) | — |
| 20:39:59 → 20:40:10 | l'ancien pod est oublié, le nouveau pas encore connu de la gateway | `503` |
| 20:40:12 | retour à la normale | `200` |

**Coupure : environ 58 secondes**, dont 31 s de démarrage du pod et environ 28 s dues au cache Eureka de la gateway.
Retour automatique, sans intervention.

## 4. Test 2 : mise à jour progressive (rolling update)

```bash
date +%T; kubectl -n foodrescue-app rollout restart deploy/offer-service
kubectl -n foodrescue-app get pods -l app.kubernetes.io/name=offer-service -w
```

| Heure | Événement | Codes vus |
|---|---|---|
| 20:42:17 | début de la mise à jour : nouveau pod créé, l'ancien continue de servir | `200` |
| ≈ 20:42:48 | nouveau pod prêt (31 s), ancien pod arrêté | `200` |
| 20:42:56 → 20:43:16 | la gateway appelle encore l'ancien pod | `503`, `000`, `500` |
| 20:43:21 | retour à la normale (plus de 4 minutes de `200` ensuite) | `200` |

**Coupure : environ 25 secondes**, contre 58 au test 1. `maxUnavailable: 0` supprime l'interruption pendant le
démarrage du nouveau pod ; les erreurs restantes viennent uniquement du cache Eureka après l'arrêt de l'ancien pod.

## 5. Test 3 : retour arrière par Git

Fait pendant SCRUM-60, par le chemin GitOps normal (PR relue, puis synchronisation Argo CD) :
- PR #109 : le frontend passe à une image précédente ; l'application ne joint plus le serveur (image construite pour
  `http://localhost:8080`), défaut visible ;
- PR #110 : `git revert` de #109, synchronisation, frontend de nouveau correct.

Procédure : `docs/ops/guide-cicd.md` (section retour arrière) et `deploy/k8s/argocd/README.md` (« Retour arrière via
Git »). Un retour arrière est une mise à jour progressive vers l'ancienne image : sous trafic, il se comporte comme le
test 2. Il ne restaure ni les bases de données ni les fichiers envoyés par les utilisateurs.

## 6. Observation (Grafana, Hubble)

Tableau de bord « Food Rescue - vue d'ensemble », 20:35 → 20:50 :
- « Erreurs HTTP 5xx par service » : pic sur api-gateway pendant les deux tests (courbe lissée sur 5 minutes) ;
- « Redémarrages de conteneurs » : aucune donnée, normal (un pod remplacé n'est pas un conteneur redémarré) ;
- « Services joignables » : une case « HORS SERVICE » par ancien pod d'offer-service, alors que le service est
  disponible ; panneau corrigé par SCRUM-38 (état par Deployment) ;
- « Flux réseau bloqués » : hausse de `POLICY_DENIED TCP`. Vérifié avec
  `hubble observe --since 30m --verdict DROPPED --protocol tcp` : ce sont les derniers paquets (`RST`) de Prometheus
  vers les adresses des pods supprimés, devenues `world` pour Cilium et donc refusées par sa règle de sortie. Sans
  gravité, sans lien avec les erreurs vues par l'utilisateur. Aucun flux bloqué depuis api-gateway.

## 7. Limites

| Limite | Conséquence |
|---|---|
| 1 replica par service | toute perte de pod coupe le service : environ 1 minute pour une suppression, 25 s pour une mise à jour |
| product-service en `Recreate` | sa mise à jour ou son retour arrière arrête l'ancien pod avant de démarrer le nouveau : coupure comparable au test 1 (environ 1 minute), pas 25 s |
| Cache Eureka de la gateway | environ 25 à 30 s d'erreurs après l'arrêt d'un pod, même quand le nouveau est prêt |
| Un seul nœud applicatif (k3s-3) | arrêt de k3s-3 = application indisponible ; au retour, les 11 JVM démarrent ensemble (environ 15 min observées le 20/12) |
| k3s-1 point de défaillance unique | plan de contrôle, PostgreSQL, RabbitMQ et monitoring sur un seul nœud : pas de haute disponibilité |
| Sondes TCP | un pod est déclaré prêt dès que le port est ouvert, pas quand ses dépendances (base, Eureka) répondent |

## 8. Pistes d'amélioration (hors périmètre)

| Piste | Gain attendu | Condition |
|---|---|---|
| 2 replicas + PodDisruptionBudget | plus de coupure lors d'un remplacement de pod | un 2e nœud applicatif (k3s-2), mémoire suffisante |
| Désinscription d'Eureka avant l'arrêt (crochet `preStop`, délai d'arrêt allongé), cache plus court dans la gateway | supprime l'essentiel des 25 s d'erreurs des mises à jour | changement des manifests et de la configuration de la gateway, à tester |
| Découverte par le DNS Kubernetes à la place d'Eureka | la gateway suit les pods prêts sans cache applicatif | déjà noté dans les points à corriger du projet |
| Sondes readiness sur `/actuator/health/readiness` | pod prêt seulement quand l'application l'est | Actuator déjà exposé par chaque service ; à valider sous contention CPU |
