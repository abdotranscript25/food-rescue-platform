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
- **Traefik interne** (`traefik/values.yaml`) : classe d'Ingress `traefik-internal`, Service ClusterIP, ne lit que les
  Ingress de `foodrescue-app`, ni tableau de bord ni CRD.
- **Network Policies** : `deploy/k8s/security/network-policies/cilium-edge.yaml` et `foodrescue-edge.yaml` ;
  dans `foodrescue-app`, la Gateway et le frontend n'acceptent que ce Traefik.

Pourquoi pas de `hostPort` 443 : le namespace applique le profil Pod Security `restricted`, qui l'interdit, et
`tailscale serve` évite d'ouvrir un port sur les autres interfaces de la VM et de gérer le renouvellement du certificat.

## Installation (dans cet ordre)

| Étape | Qui | Commande |
|---|---|---|
| 1. Namespace et droits | administrateur | `kubectl apply -f deploy/k8s/edge/namespace.yaml -f deploy/k8s/security/rbac/ops-foodrescue-edge.yaml` |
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
L'IP du Service ne change pas tant que le Service `waf` n'est pas supprimé.

## Vérifications

```bash
kubectl get ingressclass                                   # traefik-internal
kubectl -n foodrescue-edge get pods -o wide                # waf sur k3s-3, traefik-internal Running
bash deploy/k8s/edge/waf/test-waf.sh https://k3s-3.tail917879.ts.net   # depuis une machine du tailnet
kubectl -n foodrescue-edge logs deploy/waf | grep -c '"messages"'      # requêtes détectées
```

Le WAF démarre en **`DetectionOnly`** : il journalise sans bloquer, pour tester les vrais parcours (connexion, MFA,
réservation, paiement, envoi d'images) sans faux positif bloquant. Passer `MODSEC_RULE_ENGINE` à `On` dans
`waf/waf.yaml` avant d'ouvrir l'application aux utilisateurs, puis relancer `test-waf.sh` (attendu : 21/21).

## Prérequis côté application

L'Ingress de la recette (`foodrescue-internal`, SCRUM-60) doit déclarer l'hôte `k3s-3.tail917879.ts.net` au lieu de
`foodrescue.invalid` : Traefik ne route que l'hôte déclaré, et les requêtes arrivent avec ce nom. Les valeurs
`CORS_ALLOWED_ORIGINS` et `APP_FRONTEND_URL` de la recette utilisent déjà cette adresse.
