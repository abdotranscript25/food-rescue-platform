# Tests de la recette après déploiement (SCRUM-58, SCRUM-63, SCRUM-36)

À dérouler dans l'ordre après la première mise en ligne sur le cluster. Cocher `[x]` si le résultat est celui attendu. Sinon,
noter l'heure et le message, puis consulter [guide-exploitation.md](guide-exploitation.md), section 5.

**Captures 📷 :** preuves à joindre aux tickets. Ne jamais y montrer un mot de passe, un QR code MFA, un cookie ou une clé.

**Comptes fictifs à créer :** `client-a`, `client-b`, `commercant-a`, `commercant-b` et `livreur`, tous en `@example.com`.
Utiliser une fenêtre privée par compte connecté en même temps. Les mots de passe ne s'écrivent pas ici.

Adresse du site : `https://k3s-3.tail917879.ts.net`, depuis un PC connecté à Tailscale.

## 1. Démarrage

Sur k3s-3 :

```bash
kubectl -n foodrescue-app get deployments,pods,ingress
curl -s -o /dev/null -w "%{http_code}\n" https://k3s-3.tail917879.ts.net
curl -s -o /dev/null -w "%{http_code}\n" https://k3s-3.tail917879.ts.net/api/offers/available
```

- [ ] 11 déploiements `1/1`, un Ingress 📷
- [ ] Les deux adresses répondent `200` (attendre deux minutes après le démarrage si la seconde répond `503`)
- [ ] Aucun refus RabbitMQ : la commande suivante n'affiche rien après le nom des services

```bash
for s in reservation-service payment-service user-service delivery-service notification-service; do
  echo "== $s"; kubectl -n foodrescue-app logs deploy/$s | grep ACCESS_REFUSED
done
```

- [ ] Stripe est relié : [stripe-webhook.md](stripe-webhook.md), étapes 2 et 3. `stripe listen` reste ouvert pendant les tests

## 2. Parcours dans le navigateur

| | Compte | Action | Attendu |
|---|---|---|---|
| [ ] | client-a | S'inscrire comme « Client » | arrivée sur le tableau de bord |
| [ ] | client-a | « Mon profil » : enregistrer sa localisation | « Profil mis à jour » |
| [ ] | commercant-a | S'inscrire comme « Commerçant », puis enregistrer sa localisation | idem |
| [ ] | commercant-a | « Mes produits » : créer un produit avec une image | produit créé, image affichée |
| [ ] | commercant-a | « Mes offres » : nouvelle offre, quantité 5 | offre « En ligne » |
| [ ] | client-a | Commander 1 panier, **retrait en magasin**, payer avec la carte `4242 4242 4242 4242` | « Paiement réussi, merci ! » 📷 |
| [ ] | — | Terminal de `stripe listen` | `checkout.session.completed`, puis `[200]` 📷 |
| [ ] | client-a | « Mes réservations » | réservation confirmée ; il reste 4 paniers sur l'offre 📷 |
| [ ] | commercant-a | « Réservations clients » : « Valider le retrait » | « Retrait validé. Merci ! » |
| [ ] | livreur | S'inscrire comme « Livreur », « Centre de livraison » : « Passer en ligne » | « Vous êtes en ligne. » |
| [ ] | client-a | Commander 1 panier en **livraison**, payer | réservation confirmée, suivi « Recherche » |
| [ ] | livreur | Accepter la course, « J'ai récupéré le colis », puis « Marquer comme livrée » | « Livraison terminée, bravo ! » 📷 |
| [ ] | client-a | « Mes réservations » | livraison « Livrée », réservation terminée |
| [ ] | client-a | Commander, quitter la page Stripe, puis annuler dans « Mes réservations » | réservation annulée, panier remis en vente |
| [ ] | client-a | Publier un avis avec accents et apostrophe | « Merci ! Votre avis a été publié. » |

Les e-mails ne partent pas tant que le compte mail est fictif : c'est normal.

## 3. Connexion et MFA

| | Action | Attendu |
|---|---|---|
| [ ] | client-b : s'inscrire, « Sécurité (MFA) », scanner le QR code avec une application, activer | « Authentification à deux facteurs activée avec succès ! » |
| [ ] | Se déconnecter, se reconnecter avec un **nouveau** code | « Connexion réussie ! » |
| [ ] | Se déconnecter, se reconnecter aussitôt avec le **même** code | refusé 📷 |
| [ ] | Outils de développement (F12), Application, Cookies, ligne `jwt` | `HttpOnly` et `Secure` cochés, `SameSite` = `Lax` (masquer la valeur) 📷 |
| [ ] | commercant-b : s'inscrire, se déconnecter, entrer 5 mauvais mots de passe, puis le bon | « Trop de tentatives échouées » (blocage de 15 minutes) 📷 |

Continuer avec la section 4 pendant le blocage de `commercant-b`.

## 4. Accès interdits

### Depuis la console du navigateur (F12, Console)

Connecté en **client-a**, relever un numéro de réservation (`id`) :

```js
const moi = await (await fetch('/api/auth/me')).json();
console.table((await (await fetch('/api/reservations/user/' + moi.id)).json()).map(r => ({ id: r.id, statut: r.status })));
```

Puis, dans la console de **chaque compte** indiqué, en remplaçant `1` par ce numéro :

```js
const N = 1;
const essai = async (m, u) => console.log(m, u, (await fetch(u, { method: m })).status);
await essai('GET', `/api/reservations/${N}`);
await essai('GET', `/api/payments/reservation/${N}`);
await essai('PUT', `/api/reservations/${N}/confirm`);
await essai('PUT', `/api/reservations/${N}/complete`);
await essai('GET', '/api/reservations');
await essai('PUT', '/api/offers/1/increment?quantity=100');
```

La dernière ligne (`increment`) demande une image de la Gateway construite après la PR #106 (commit `c8b9596` ou plus
récent) : avant ce correctif, cette requête fait tourner la Gateway en boucle.

| | Compte | Attendu |
|---|---|---|
| [ ] | client-a (propriétaire) | `200`, `200`, puis quatre fois `403` |
| [ ] | client-b | `403` partout 📷 |
| [ ] | commercant-b, après son blocage | `403` partout 📷 |

### Depuis un terminal

```bash
U=https://k3s-3.tail917879.ts.net
# 1. Sans connexion
curl -s -o /dev/null -w "%{http_code}\n" $U/api/reservations/1
# 2. Inscription comme administrateur
curl -s -X POST $U/api/auth/register -H 'Content-Type: application/json' \
  -d '{"firstName":"Faux","lastName":"Compte","email":"faux-compte@example.com","password":"MotDePasse-123","role":"ADMIN"}'; echo
# 3. Requête venant d'un autre site, avec un cookie
curl -s -o /dev/null -w "%{http_code}\n" -X POST $U/api/auth/logout -H 'Cookie: jwt=faux' -H 'Origin: https://autre-site.example'
# 4. Faux message Stripe
curl -s -o /dev/null -w "%{http_code}\n" -X POST $U/api/payments/webhook -H 'Content-Type: application/json' \
  -H 'Stripe-Signature: t=1,v1=faux' -d '{}'
```

- [ ] 1 : `401` ou `403`
- [ ] 2 : `403`, « Ce rôle ne peut pas être choisi à l'inscription. » 📷
- [ ] 3 : `403` 📷
- [ ] 4 : `400`

Limite de connexion (attendre une minute avant et après) :

```bash
for i in $(seq 1 35); do
  curl -s -o /dev/null -w "%{http_code} " -X POST $U/api/auth/login -H 'Content-Type: application/json' \
    -H "X-Forwarded-For: 203.0.113.$i" -d "{\"email\":\"inconnu$i@example.com\",\"password\":\"x\"}"
done; echo
```

- [ ] Les dernières réponses sont `429`, malgré la fausse adresse différente à chaque requête 📷

## 5. Réseau

À faire avec l'administrateur du cluster : Hubble n'est pas accessible aux comptes OPS limités. Commandes :
[network-policies/README.md](../../deploy/k8s/security/network-policies/README.md), « Preuve avec Hubble ».

- [ ] Flux entre services `FORWARDED` 📷
- [ ] Pod de test non autorisé : `DROPPED` 📷
- [ ] Route de stock d'offer-service appelée depuis la Gateway : `403` 📷
- [ ] payment-service joint `api.stripe.com` 📷

## 6. WAF

### Avant le blocage : chercher les faux positifs

Le WAF est en `DetectionOnly`. Après les sections 2 et 3, et **avant** toute attaque de test :

```bash
kubectl -n foodrescue-edge logs deploy/waf --since=2h | grep '"messages"'
```

- [ ] Aucune ligne ne correspond à une action normale du parcours. Sinon, ajouter une exception limitée à une route et à
  un champ dans `exclusions-avant-crs.conf`, par une PR, puis refaire l'action

### Passage en blocage

1. PR : `MODSEC_RULE_ENGINE` à `On` dans `deploy/k8s/edge/waf/waf.yaml`.
2. Après le merge, sur k3s-3 : `git pull`, `kubectl apply -k deploy/k8s/edge/waf`, puis
   `kubectl -n foodrescue-edge rollout status deploy/waf`.
3. `bash deploy/k8s/edge/waf/test-waf.sh https://k3s-3.tail917879.ts.net attaques`

- [ ] `10 OK, 0 échec(s)` 📷
- [ ] Refaire une commande payée et une livraison (section 2) : tout fonctionne encore 📷

Ne pas oublier `attaques` : sans ce mot, le script envoie aussi des requêtes normales prévues pour un faux site qui accepte
tout. Le vrai site refuse, à raison, celles qui demandent une connexion ou viennent de `localhost:5173`.

**Retour en arrière :** remettre `DetectionOnly` par une PR, puis refaire l'étape 2.

## 7. Après les tests

| Ticket | Peut être clôturé quand |
|---|---|
| SCRUM-63 | sections 3 et 4 conformes, captures jointes |
| SCRUM-58 | section 6 conforme, WAF en `On`, captures jointes |
| SCRUM-36 | section 5 conforme, aucun `ACCESS_REFUSED`, captures jointes |
| SCRUM-42 | guides corrigés avec ce qui a été constaté pendant le déploiement |
