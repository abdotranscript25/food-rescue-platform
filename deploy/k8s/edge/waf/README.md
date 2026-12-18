# WAF : ModSecurity + OWASP CRS (SCRUM-58)

Choix de l'ADR-001 : **ModSecurity + OWASP Core Rule Set (CRS), variante Nginx**, image officielle
`owasp/modsecurity-crs` (CRS 4 LTS). Le WAF est l'unique entrée de l'application : il termine le HTTPS, inspecte
chaque requête, bloque les attaques reconnues et transmet le reste au contrôleur d'entrée interne (Traefik), qui
route `/api` vers la Gateway et `/` vers le frontend. Le WAF ne remplace ni l'authentification, ni les contrôles
d'autorisation, ni la protection CSRF (SCRUM-63).

Cette première étape est une **preuve de concept locale** (Docker), testable sans le cluster.

| Fichier | Rôle |
|---|---|
| `docker-compose.waf.yml` | WAF + application factice (`whoami`) qui renvoie la requête reçue |
| `exclusions-avant-crs.conf` | exceptions ciblées aux règles CRS (une route, un champ) |
| `test-waf.sh` | 10 attaques qui doivent être refusées, 11 requêtes normales de l'application qui doivent passer |

## Lancer et tester

```bash
docker compose -f deploy/k8s/edge/waf/docker-compose.waf.yml up -d
bash deploy/k8s/edge/waf/test-waf.sh                 # attendu : 21 OK, 0 échec
docker logs waf-modsecurity                         # journal d'audit JSON des requêtes refusées
docker compose -f deploy/k8s/edge/waf/docker-compose.waf.yml down
```

Mode détection (journalise sans bloquer, pour repérer les faux positifs sur de vrais parcours) :
`WAF_MODE=DetectionOnly docker compose -f deploy/k8s/edge/waf/docker-compose.waf.yml up -d`.

Devant la vraie application (Compose principal lancé, Gateway sur le port 8080 de la machine) :
`WAF_BACKEND=http://host.docker.internal:8080 docker compose -f deploy/k8s/edge/waf/docker-compose.waf.yml up -d`.

## Résultats (18 décembre 2026)

| Attaque | Résultat |
|---|---|
| Injection SQL (paramètre, UNION, email de connexion) | 403 |
| XSS (paramètre, commentaire d'avis en JSON) | 403 |
| Injection de commande, Log4Shell dans un en-tête, scanner `sqlmap` | 403 |
| Traversée de répertoires, méthode TRACE | 400 / 405 (rejet par Nginx avant ModSecurity) |

Requêtes normales transmises (200) : accueil, liste et détail des offres, connexion, inscription et changement
de mot de passe avec caractères spéciaux, réservation, mise à jour (PUT) et suppression (DELETE) d'offre, avis
avec apostrophe et accents, préflight CORS.

Vérifié aussi : un jeton envoyé en cookie ou en `Authorization` avec une attaque n'apparaît pas dans les journaux.

## Réglages et pourquoi

| Réglage | Valeur | Pourquoi |
|---|---|---|
| Paranoïa | 1 | règles les plus fiables, peu de faux positifs ; à monter après observation |
| Seuil d'anomalie entrant / sortant | 5 / 4 | valeurs CRS par défaut : une règle critique suffit à bloquer |
| Méthodes autorisées | GET HEAD POST PUT PATCH DELETE OPTIONS | l'API utilise PUT, PATCH et DELETE, refusés par défaut |
| Journal d'audit | JSON, parties `AHZ`, requêtes refusées seulement | pas d'en-têtes de requête (Cookie, Authorization), de corps ni de `Set-Cookie` |
| Image | version et empreinte figées | pas de changement de règles sans PR |

Exceptions (`exclusions-avant-crs.conf`) : seuls les champs de mot de passe de `/api/auth/login`, `/register` et
`/update-password` ne sont pas inspectés. Un mot de passe fort peut contenir `' " ; -- < >` et il est haché, jamais
réaffiché ni injecté dans une requête SQL. Vérifié : le même mot de passe est bloqué sur une autre route, et une
injection dans le champ email de la connexion reste bloquée.

## Étapes suivantes (cluster)

1. Certificat HTTPS : les certificats HTTPS de Tailscale sont activés (`CertDomains` contient
   `k3s-3.tail917879.ts.net`). Récupérer le certificat sur k3s-3 (`tailscale cert`) pour l'URL `https://k3s-3.tail917879.ts.net`.
2. Déployer le WAF sur k3s-3 (accord de l'équipe), seule entrée, écoute sur l'interface Tailscale uniquement ;
   `BACKEND` = Service ClusterIP du Traefik interne.
3. Mode `DetectionOnly` pendant les tests des parcours réels (connexion, MFA, réservation, paiement, envoi d'images),
   ajout d'exceptions minimales si besoin, puis passage en `On` avant toute exposition.
4. Network Policies : n'autoriser vers le Traefik interne que le WAF, et vérifier le label réel de Traefik utilisé
   dans `entree-depuis-traefik` (`deploy/k8s/security/network-policies/`).
5. Webhook Stripe `/api/payments/webhook` : tester en mode `DetectionOnly` avec des événements Stripe de test avant
   le blocage.
