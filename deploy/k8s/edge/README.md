# Entrée du cluster : WAF + Traefik interne (SCRUM-58)

Chaîne d'entrée retenue par l'ADR-001, déployée dans le namespace `foodrescue-edge` :

```
navigateur (tailnet) --HTTPS--> tailscale serve (k3s-3) --HTTP--> WAF ModSecurity --> Traefik interne --> api-gateway (/api)
                                certificat k3s-3.tail917879.ts.net                  (traefik-internal)  --> frontend (/)
```

- **HTTPS** : `tailscale serve` sur k3s-3 présente le certificat Tailscale de `k3s-3.tail917879.ts.net` et le
  renouvelle seul. L'adresse n'est joignable que depuis le tailnet, jamais depuis Internet.
- **WAF** (`waf/`) : même image et mêmes règles que la preuve de concept locale (21/21 tests). Il accepte uniquement
  le trafic de l'hôte k3s-3 (Network Policy Cilium) et transmet au Traefik interne.
- **Traefik interne** (`traefik/values.yaml`) : classe d'Ingress `traefik-internal` (pas celle par défaut), Service
  ClusterIP avec le seul port `web`, image figée par empreinte, ne lit que les Ingress de `foodrescue-app`, ni tableau
  de bord, ni API, ni CRD, ni métriques.
- **Droits de Traefik** : aucun accès aux Secrets de `foodrescue-infra` ni de `foodrescue-edge`. Un Role dans
  `foodrescue-app` seulement, et un ClusterRole limité aux IngressClass et aux nœuds (en-tête de `traefik/values.yaml`
  pour le détail, et pourquoi `rbac.namespaced` du chart n'est pas utilisé).
- **Network Policies** : `deploy/k8s/security/network-policies/cilium-edge.yaml` et `foodrescue-edge.yaml` ;
  dans `foodrescue-app`, la Gateway et le frontend n'acceptent que ce Traefik.
- **Services ClusterIP seulement** : la ValidatingAdmissionPolicy `foodrescue-services-internes`
  (`deploy/k8s/security/policies/services-internes.yaml`) couvre aussi `foodrescue-edge`, sans exception.

## Joignable uniquement depuis Tailscale, sur k3s-3

Aucun port n'est ouvert sur les nœuds :
1. **Pas de NodePort ni de LoadBalancer** : refusés par la politique d'admission dans `foodrescue-edge` (ils écoutent sur
   toutes les interfaces, réseau local compris, via ServiceLB).
2. **Pas de `hostPort` ni de `hostNetwork`** : refusés par le profil Pod Security `restricted` du namespace.
3. **`tailscale serve`** sur k3s-3 est le seul point d'écoute. Il tourne dans `tailscaled` et n'écoute que sur les
   adresses Tailscale de k3s-3 (100.x et fd7a:…), pas sur l'interface du réseau local. Il termine le HTTPS avec le
   certificat de `k3s-3.tail917879.ts.net` et transmet en HTTP au Service ClusterIP du WAF.
4. **Le WAF n'accepte que l'hôte k3s-3** (`waf-entree-depuis-hote`, Cilium `fromEntities: host`) : aucun pod du
   cluster ne peut le contourner ou l'appeler directement. Le pod est épinglé sur k3s-3 (`nodeSelector`), car
   l'entité `host` désigne le nœud local.
5. **Traefik n'accepte que le WAF**, et la Gateway et le frontend n'acceptent que Traefik.

Vérification depuis une machine du réseau local de k3s-3 (hors tailnet) : `curl -k https://<IP LAN de k3s-3>` doit
échouer (connexion refusée), et `sudo ss -ltnp | grep ':443'` sur k3s-3 ne doit montrer que des adresses 100.x / fd7a:.

## Installation (dans cet ordre)

| Étape | Qui | Commande |
|---|---|---|
| 1. Namespace et droits | administrateur | `kubectl apply -f deploy/k8s/edge/namespace.yaml -f deploy/k8s/security/rbac/ops-foodrescue-edge.yaml` |
| 1 bis. Services ClusterIP seulement | administrateur | `kubectl apply -f deploy/k8s/security/policies/services-internes.yaml` |
| 2. Règles Cilium | administrateur | `kubectl apply -f deploy/k8s/security/network-policies/cilium-edge.yaml` |
| 3. Traefik interne | administrateur | voir l'en-tête de `traefik/values.yaml` (`helm upgrade --install ... --version 42.4.3`) |
| 4. WAF | OPS de `foodrescue-edge` | `kubectl apply -k deploy/k8s/edge/waf` |
| 5. Network Policies standard | OPS | `kubectl apply -f deploy/k8s/security/network-policies/foodrescue-edge.yaml` |
| 6. HTTPS du tailnet | sur k3s-3 | voir ci-dessous |

Étape 6, sur k3s-3 (les certificats HTTPS sont activés sur le tailnet) :
```bash
WAF_IP=$(kubectl -n foodrescue-edge get svc waf -o jsonpath='{.spec.clusterIP}')
sudo tailscale serve --bg --https=443 "http://${WAF_IP}:8080"
tailscale serve status          # https://k3s-3.tail917879.ts.net -> http://<IP du WAF>:8080
```
L'IP du Service ne change pas tant que le Service `waf` n'est pas supprimé. La configuration de `tailscale serve --bg`
est conservée par `tailscaled` après un redémarrage de la VM.

## Vérifications

```bash
kubectl get ingressclass                                   # traefik-internal
kubectl -n foodrescue-edge get pods -o wide                # waf sur k3s-3, traefik-internal Running
bash deploy/k8s/edge/waf/test-waf.sh https://k3s-3.tail917879.ts.net attaques   # depuis le tailnet ; échoue tant que le WAF ne bloque pas
kubectl -n foodrescue-edge logs deploy/waf | grep -c '"messages"'      # requêtes détectées
```

Le WAF démarre en **`DetectionOnly`** : il journalise sans bloquer, pour tester les vrais parcours (connexion, MFA,
réservation, paiement, envoi d'images) sans faux positif bloquant. Passer `MODSEC_RULE_ENGINE` à `On` dans
`waf/waf.yaml` avant d'ouvrir l'application aux utilisateurs, puis relancer `test-waf.sh` en mode `attaques` (attendu :
10 OK). Déroulé complet : [tests-recette.md](../../../docs/ops/tests-recette.md).

## Essai sur un cluster jetable

Avant la PR, sur un k3s v1.34 local (Docker), avec ces fichiers et l'Ingress de la recette (hôte remplacé) :
- `/api/offers` -> api-gateway, `/` -> frontend, autre hôte -> 404 ;
- compte de service de Traefik : Secrets de `foodrescue-infra` et `foodrescue-edge` refusés, IngressClass autorisée ;
  aucune erreur ni `forbidden` dans ses journaux ;
- Service NodePort dans `foodrescue-edge` refusé par la politique, ClusterIP accepté ;
- pods WAF et Traefik admis par le profil `restricted` ; chaîne WAF -> Traefik -> gateway OK ; une injection SQL est
  journalisée (règles 942100, 949110) sans être bloquée, comme attendu en `DetectionOnly`.

## Prérequis côté application

L'Ingress de la recette (`foodrescue-internal`, SCRUM-60) doit déclarer l'hôte `k3s-3.tail917879.ts.net` au lieu de
`foodrescue.invalid` : Traefik ne route que l'hôte déclaré, et les requêtes arrivent avec ce nom. Les valeurs
`CORS_ALLOWED_ORIGINS` et `APP_FRONTEND_URL` de la recette utilisent déjà cette adresse.
