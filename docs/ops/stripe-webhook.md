# Recevoir les confirmations de paiement Stripe sur le cluster (SCRUM-58)

Après un paiement, Stripe envoie un message (webhook) à `/api/payments/webhook`. C'est lui qui confirme la réservation.
L'adresse du cluster n'est joignable que depuis Tailscale : Stripe ne peut pas l'appeler. Sans solution, le client paie,
puis sa réservation est annulée après 40 minutes.

**Solution pour la recette et la démonstration :** `stripe listen`, l'outil officiel de Stripe. Il se connecte lui-même
à Stripe, reçoit les messages et les transmet à payment-service. Aucun port n'est ouvert sur Internet.

Il tourne dans le cluster, dans le pod `stripe-listener` (`deploy/k8s/apps/base/stripe-listener.yaml`), déployé par
Argo CD comme les autres services. Plus besoin de laisser un terminal ouvert : le pod démarre avec le cluster et
redémarre seul en cas d'erreur.

```
Stripe  <--connexion sortante--  pod stripe-listener  --HTTP interne-->  payment-service
```

Uniquement avec Stripe en **mode test**. Pour un vrai service, il faudrait une adresse publique et un webhook créé dans Stripe.

## Relais dans le cluster (solution normale)

**Mise en place (une fois, administrateur du cluster), dans cet ordre :**

1. Règles réseau : `kubectl apply -f deploy/k8s/security/network-policies/cilium-stripe-listener.yaml`, puis
   `kubectl apply -f deploy/k8s/security/network-policies/foodrescue-app.yaml` (payment-service accepte le relais).
2. Synchroniser Argo CD : le pod `stripe-listener` démarre.
3. Arrêter `stripe listen` s'il tourne encore sur k3s-3 (`Ctrl+C`) : deux relais transmettraient chaque message deux fois.
4. Vérifier que payment-service connaît le secret de signature du relais (aucun secret n'est affiché) :

```bash
A=$(kubectl -n foodrescue-app exec deploy/stripe-listener -- sh -c 'stripe listen --print-secret --skip-update --device-name foodrescue-recette' | tr -d '\r\n' | sha256sum)
B=$(kubectl -n foodrescue-app get secret payment-service-runtime -o jsonpath='{.data.STRIPE_WEBHOOK_SECRET}' | base64 -d | sha256sum)
[ "$A" = "$B" ] && echo "OK : même secret" || echo "DIFFÉRENT : refaire l'étape 2 plus bas, avec la commande du relais"
unset A B
```

Si le secret est différent, refaire l'étape 2 plus bas en remplaçant `W=$(stripe listen --print-secret)` par
`W=$(kubectl -n foodrescue-app exec deploy/stripe-listener -- sh -c 'stripe listen --print-secret --skip-update --device-name foodrescue-recette' | tr -d '\r\n')`.

**Vérifier qu'il fonctionne :**

```bash
kubectl -n foodrescue-app get deploy stripe-listener               # 1/1
kubectl -n foodrescue-app logs deploy/stripe-listener --tail=20    # « Ready! », puis une ligne par paiement
```

Après un paiement avec la carte de test `4242 4242 4242 4242` : `checkout.session.completed`, puis `[200]`. Le secret
affiché au démarrage est masqué (`whsec_[masqué]`) : il n'arrive ni dans `kubectl logs` ni dans Loki.

**Message manqué** (relais arrêté pendant un paiement) : dans le pod,
`kubectl -n foodrescue-app exec deploy/stripe-listener -- stripe events resend <evt_...> --skip-update`. Le relais le transmet à nouveau.

## Solution de secours : `stripe listen` à la main sur k3s-3

Si le pod ne peut pas tourner. Le message passe alors par le WAF :
`stripe listen (k3s-3) --HTTPS--> WAF --> Traefik --> api-gateway --> payment-service`.
Ne jamais lancer les deux en même temps : `kubectl -n foodrescue-app scale deploy/stripe-listener --replicas=0` d'abord.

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
| `[400]` | secret de signature différent | refaire l'étape 2 (avec le relais : vérification ci-dessus) |
| `[403]` | bloqué par le WAF ou la Gateway | journaux du WAF, [guide-exploitation.md](guide-exploitation.md), section 4 |
| `[404]` | application ou Ingress pas encore déployés | `kubectl -n foodrescue-app get deploy,ingress` |
| `[500]` | erreur dans payment-service | `kubectl -n foodrescue-app logs deploy/payment-service --tail=50` |
| `[502]`, `[504]` | WAF, Traefik ou application arrêtés | [guide-exploitation.md](guide-exploitation.md), section 5 |
| rien ne s'affiche | `stripe listen` lancé avec un autre compte Stripe | refaire l'`export` de l'étape 2 |
| pod `stripe-listener` qui redémarre en boucle | Stripe injoignable ou clé refusée | `kubectl -n foodrescue-app logs deploy/stripe-listener --previous`, règle `cilium-stripe-listener.yaml` |

**« Erreur de paiement » sur le site, avant même la page Stripe** (payment-service n'arrive pas à créer le paiement) :

| Cause | Vérification | Que faire |
|---|---|---|
| Montant trop petit | un panier de 5 MAD a été refusé, 66 MAD accepté (20/12/2026) | tester avec un panier plus cher ; Stripe impose un montant minimum par devise |
| payment-service ne joint pas Stripe | `kubectl -n foodrescue-app exec deploy/payment-service -- curl -s -o /dev/null -w "%{http_code}" https://api.stripe.com` : `404` attendu, `000` = injoignable | vérifier `ndots: "2"` dans `payment-service.yaml` et les règles Cilium ([network-policies/README.md](../../deploy/k8s/security/network-policies/README.md)) |
| Clé Stripe absente ou fausse | tableau de bord Stripe, section des journaux d'API | [gestion-secrets.md](gestion-secrets.md) |

payment-service n'écrit pas l'erreur de Stripe dans ses journaux : le détail se lit seulement dans le tableau de bord
Stripe.

**Message manqué** (outil arrêté pendant un paiement, ou erreur) : relancer `stripe listen`, puis, dans un autre terminal
avec la même clé, `stripe events resend <evt_...>`. L'identifiant est dans le tableau de bord Stripe, section des
événements. Le faire dans les 40 minutes, avant l'annulation de la réservation. Un message reçu deux fois est ignoré.
