# payment-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/security/SecurityConfig.java) · —

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 34

**Créer une session Stripe de test** · Session · [processPayment](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/controller/PaymentController.java) · [PaymentControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/test/java/com/foodrescue/paymentservice/controller/PaymentControllerTest.java)

`POST /api/payments`

Entrée · `@RequestBody PaymentRequest request`

Exemple · `POST $BASE_URL/api/payments`

~~~json
{
  "reservationId": 12,
  "clientId": "00000000-0000-4000-8000-000000000001",
  "amount": 15,
  "paymentMethod": "CARD"
}
~~~

Réponse · 200 · `PaymentDto`

Extrait de réponse

~~~json
{
  "reservationId": 12,
  "status": "PENDING",
  "amount": 15,
  "checkoutUrl": "<URL_CHECKOUT_TEST>"
}
~~~

Contrôle · 409 montant de réservation invalide.

## OP 35

**Traiter la notification Stripe signée** · Stripe signé · [handleStripeWebhook](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/controller/PaymentController.java) · [PaymentControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/test/java/com/foodrescue/paymentservice/controller/PaymentControllerTest.java)

`POST /api/payments/webhook`

Entrée · `@RequestBody String payload, @RequestHeader("Stripe-Signature") String sigHeader`

Exemple · `POST $BASE_URL/api/payments/webhook` avec le corps brut et Stripe-Signature fournis par le simulateur Stripe de test

Réponse · 200 · `String` — Webhook reçu

Contrôle · 400 signature invalide.

## OP 36

**Consulter le paiement lié** · Session · [getByReservation](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/controller/PaymentController.java) · [PaymentControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/test/java/com/foodrescue/paymentservice/controller/PaymentControllerTest.java)

`GET /api/payments/reservation/{reservationId}`

Entrée · `@PathVariable Long reservationId`

Exemple · `GET $BASE_URL/api/payments/reservation/12`

Réponse · 200 · `PaymentDto`

Extrait de réponse

~~~json
{
  "reservationId": 12,
  "status": "SUCCESS",
  "amount": 15
}
~~~

Contrôle · 404 paiement absent.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [PaymentDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/dto/PaymentDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|reservationId|`Long`|—|
|clientId|`String`|—|
|amount|`Double`|—|
|currency|`String`|—|
|status|`PaymentStatus`|—|
|paymentMethod|`String`|—|
|createdAt|`LocalDateTime`|—|
|checkoutUrl|`String`|—|

### [OfferResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/dto/OfferResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|merchantId|`String`|—|

### [ReservationDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/dto/ReservationDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|consumerId|`String`|—|
|offerId|`Long`|—|
|deliveryType|`String`|—|
|totalPrice|`BigDecimal`|—|
|status|`String`|—|

### [PaymentRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/dto/PaymentRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|reservationId|`Long`|—|
|clientId|`String`|—|
|amount|`Double`|—|
|paymentMethod|`String`|—|

[PaymentStatus.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/model/PaymentStatus.java) ·  PENDING, SUCCESS, FAILED

### [UserProfileResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/payment-service/src/main/java/com/foodrescue/paymentservice/dto/UserProfileResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|address|`String`|—|
|city|`String`|—|
|latitude|`Double`|—|
|longitude|`Double`|—|
