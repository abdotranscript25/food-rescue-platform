# reservation-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/security/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 51

**Lister les réservations** · A/S · [getAllReservations](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations`

Entrée · `Authentication authentication`

Exemple · `GET $BASE_URL/api/reservations`

Réponse · 200 · `List<ReservationDto>` — tableau JSON, par exemple [] si vide

Contrôle · 403 sans privilège.

## OP 52

**Lire les réservations enrichies du client** · C/M/A/S · [getReservationsByUser](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations/user/{consumerId}`

Entrée · `@PathVariable String consumerId, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `GET $BASE_URL/api/reservations/user/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `List<ReservationEnrichedResponse>` — tableau JSON, par exemple [] si vide

Contrôle · 403 hors propriété.

## OP 53

**Consulter les commandes du commerce** · C/M/A/S · [getReservationsByMerchant](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations/merchant/{merchantId}`

Entrée · `@PathVariable String merchantId, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `GET $BASE_URL/api/reservations/merchant/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `List<ReservationEnrichedResponse>` — tableau JSON, par exemple [] si vide

Contrôle · Tester un autre marchand.

## OP 54

**Filtrer par état** · A/S · [getReservationsByStatus](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations/status/{status}`

Entrée · `@PathVariable ReservationStatus status, Authentication authentication`

Exemple · `GET $BASE_URL/api/reservations/status/PENDING`

Réponse · 200 · `List<ReservationDto>` — tableau JSON, par exemple [] si vide

Extrait de réponse

~~~json
[
  {
    "id": 12,
    "status": "PENDING"
  }
]
~~~

Contrôle · 403 sans privilège.

## OP 55

**Lire la réservation autorisée** · C/M/A/S · [getReservationById](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations/{id}`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `GET $BASE_URL/api/reservations/12`

Réponse · 200 · `ReservationDto`

Contrôle · 404 absente.

## OP 56

**Estimer les frais de livraison** · C/M/A/S · [estimateDeliveryFee](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`GET /api/reservations/estimate-delivery-fee`

Entrée · `@RequestParam Long offerId, @RequestParam String consumerId, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `GET $BASE_URL/api/reservations/estimate-delivery-fee?offerId=8&consumerId=00000000-0000-4000-8000-000000000001`

Réponse · 200 · `BigDecimal`

Contrôle · Omettre offerId.

## OP 57

**Réserver entre 1 et 100 portions** · C/M/A · [createReservation](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`POST /api/reservations`

Entrée · `@RequestBody ReservationDto reservationDto, @RequestHeader(value = "Authorization", required = false) String authHeader, Principal principal`

Exemple · `POST $BASE_URL/api/reservations`

~~~json
{
  "offerId": 8,
  "consumerId": "00000000-0000-4000-8000-000000000001",
  "quantity": 1,
  "deliveryType": "PICKUP"
}
~~~

Réponse · 200 · `ReservationDto`

Extrait de réponse

~~~json
{
  "id": 12,
  "quantity": 1,
  "totalPrice": 15,
  "deliveryType": "PICKUP",
  "deliveryFee": 0,
  "status": "PENDING"
}
~~~

Contrôle · 409 stock insuffisant.

## OP 58

**Confirmer après paiement** · S interne · [confirmReservationPayment](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`PUT /api/reservations/{id}/confirm`

Entrée · `@PathVariable Long id`

Exemple · `PUT $BASE_URL/api/reservations/12/confirm`

Réponse · 200 · `ReservationDto`

Contrôle · 404 réservation absente.

## OP 59

**Annuler et restituer le stock** · C/M/D/A/S · [cancelReservation](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`PUT /api/reservations/{id}/cancel`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/reservations/12/cancel`

Réponse · 200 · `ReservationDto`

Contrôle · 400 déjà annulée.

## OP 60

**Clôturer après remise** · M/D/A/S · [completeReservation](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/controller/ReservationController.java) · [ReservationControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/test/java/com/foodrescue/reservationservice/controller/ReservationControllerTest.java)

`PUT /api/reservations/{id}/complete`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/reservations/12/complete`

Réponse · 200 · `ReservationDto`

Contrôle · 403 marchand non concerné.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [OfferResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/dto/OfferResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|productId|`Long`|—|
|merchantId|`String`|—|
|title|`String`|—|
|description|`String`|—|
|imageUrl|`String`|—|
|originalPrice|`BigDecimal`|—|
|discountedPrice|`BigDecimal`|—|
|quantity|`Integer`|—|
|remainingQuantity|`Integer`|—|
|status|`String`|—|
|expiresAt|`LocalDateTime`|—|

### [ReservationDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/dto/ReservationDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|consumerId|`String`|—|
|offerId|`Long`|—|
|quantity|`Integer`|—|
|totalPrice|`BigDecimal`|—|
|status|`ReservationStatus`|—|
|deliveryType|`DeliveryType`|—|
|deliveryFee|`BigDecimal`|—|
|reservationDate|`LocalDateTime`|—|
|cancelledAt|`LocalDateTime`|—|

[DeliveryType.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/entity/DeliveryType.java) ·  PICKUP, DELIVERY

### [ReservationEvent.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/dto/ReservationEvent.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|reservationId|`String`|—|
|offerId|`String`|—|
|userEmail|`String`|—|
|status|`String`|—|
|message|`String`|—|

### [UserProfileResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/dto/UserProfileResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|email|`String`|—|
|phone|`String`|—|
|address|`String`|—|
|city|`String`|—|
|latitude|`Double`|—|
|longitude|`Double`|—|

[ReservationStatus.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/entity/ReservationStatus.java) ·  PENDING, CONFIRMED, CANCELLED, COMPLETED, EXPIRED

### [ReservationEnrichedResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/reservation-service/src/main/java/com/foodrescue/reservationservice/dto/ReservationEnrichedResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|quantity|`Integer`|—|
|totalPrice|`BigDecimal`|—|
|status|`ReservationStatus`|—|
|reservationDate|`LocalDateTime`|—|
|cancelledAt|`LocalDateTime`|—|
|consumer|`UserProfileResponse`|—|
|offer|`OfferResponse`|—|
