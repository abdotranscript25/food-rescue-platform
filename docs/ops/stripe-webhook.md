# Recevoir les confirmations de paiement Stripe sur le cluster (SCRUM-58)

Après un paiement, Stripe envoie un message (webhook) à `/api/payments/webhook`. C'est lui qui confirme la réservation.
L'adresse du cluster n'est joignable que depuis Tailscale : Stripe ne peut pas l'appeler. Sans solution, le client paie,
puis sa réservation est annulée après 40 minutes.

**Solution pour la recette et la démonstration :** `stripe listen`, l'outil officiel de Stripe, tourne sur k3s-3. Il se
connecte lui-même à Stripe, reçoit les messages et les transmet au site, en passant par le WAF. Aucun port n'est ouvert sur Internet.

```
Stripe  <--connexion sortante--  stripe listen (k3s-3)  --HTTPS-->  WAF --> Traefik --> api-gateway --> payment-service
```

Uniquement avec Stripe en **mode test**. Pour un vrai service, il faudrait une adresse publique et un webhook créé dans Stripe.

## 1. Installation (une fois, sur k3s-3)

```bash
curl -s https://packages.stripe.dev/api/security/keypair/stripe-cli-gpg/public | gpg --dearmor | sudo tee /usr/share/keyrings/stripe.gpg > /dev/null
echo "deb [signed-by=/usr/share/keyrings/stripe.gpg] https://packages.stripe.dev/stripe-cli-debian-local stable main" | sudo tee /etc/apt/sources.list.d/stripe.list
sudo apt update && sudo apt install stripe
stripe version
```

## 2. Enregistrer le secret de signature (une fois)

Prérequis : `payment-service-runtime` contient la clé de test du compte Stripe de l'équipe, et payment-service est déployé.
La clé est lue dans le Secret, sans être affichée ni écrite sur le disque : l'outil et l'application utilisent ainsi le même compte.

```bash
export STRIPE_API_KEY=$(kubectl -n foodrescue-app get secret payment-service-runtime -o jsonpath='{.data.STRIPE_SECRET_KEY}' | base64 -d)
case "$STRIPE_API_KEY" in sk_test_*|rk_test_*) echo "OK : clé de test";; *) echo "STOP : ce n'est pas une clé de test"; unset STRIPE_API_KEY;; esac
```

```bash
W=$(stripe listen --print-secret)
case "$W" in
  whsec_*) kubectl -n foodrescue-app patch secret payment-service-runtime --type merge \
             --patch-file <(printf '{"data":{"STRIPE_WEBHOOK_SECRET":"%s"}}' "$(printf %s "$W" | base64 -w0)")
           kubectl -n foodrescue-app rollout restart deploy/payment-service ;;
  *) echo "STOP : secret non reçu, rien n'a été modifié" ;;
esac
unset W
```

Ce secret ne change pas quand `stripe listen` redémarre. Recommencer cette étape si la clé Stripe ou la machine change.

## 3. Lancer avant chaque test ou démonstration

Dans un terminal qui reste ouvert (refaire d'abord l'`export` de l'étape 2 dans un nouveau terminal) :

```bash
stripe listen --events checkout.session.completed,checkout.session.expired \
  --forward-to https://k3s-3.tail917879.ts.net/api/payments/webhook
```

Faire un paiement avec la carte de test `4242 4242 4242 4242`, une date future et un code quelconque.
Attendu dans ce terminal : `checkout.session.completed`, puis `[200]`. La réservation passe à `CONFIRMED`.

`Ctrl+C` pour arrêter, puis `unset STRIPE_API_KEY`.

## 4. Dépannage

| Réponse affichée | Cause probable | Que faire |
|---|---|---|
| `[400]` | secret de signature différent | refaire l'étape 2 |
| `[403]` | bloqué par le WAF ou la Gateway | journaux du WAF, [guide-exploitation.md](guide-exploitation.md), section 4 |
| `[404]` | application ou Ingress pas encore déployés | `kubectl -n foodrescue-app get deploy,ingress` |
| `[500]` | erreur dans payment-service | `kubectl -n foodrescue-app logs deploy/payment-service --tail=50` |
| `[502]`, `[504]` | WAF, Traefik ou application arrêtés | [guide-exploitation.md](guide-exploitation.md), section 5 |
| rien ne s'affiche | `stripe listen` lancé avec un autre compte Stripe | refaire l'`export` de l'étape 2 |

**Message manqué** (outil arrêté pendant un paiement, ou erreur) : relancer `stripe listen`, puis, dans un autre terminal
avec la même clé, `stripe events resend <evt_...>`. L'identifiant est dans le tableau de bord Stripe, section des
événements. Le faire dans les 40 minutes, avant l'annulation de la réservation. Un message reçu deux fois est ignoré.
