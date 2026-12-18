# delivery-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/config/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 44

**Voir les missions disponibles** · D · [getAvailableDeliveries](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/controller/DeliveryController.java) · [DeliveryControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/test/java/com/foodrescue/deliveryservice/controller/DeliveryControllerTest.java)

`GET /api/deliveries/available`

Entrée · `aucun paramètre`

Exemple · `GET $BASE_URL/api/deliveries/available`

Réponse · 200 · `List<Delivery>` — tableau JSON, par exemple [] si vide

Contrôle · Tester sans rôle DRIVER.

## OP 45

**Consulter ses missions** · D · [getDriverDeliveries](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/controller/DeliveryController.java) · [DeliveryControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/test/java/com/foodrescue/deliveryservice/controller/DeliveryControllerTest.java)

`GET /api/deliveries/driver`

Entrée · `@RequestHeader("Authorization") String authHeader`

Exemple · `GET $BASE_URL/api/deliveries/driver`

Réponse · 200 · `List<Delivery>` — tableau JSON, par exemple [] si vide

Contrôle · Tester avec une session expirée.

## OP 46

**Accepter une mission** · D · [acceptDelivery](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/controller/DeliveryController.java) · [DeliveryControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/test/java/com/foodrescue/deliveryservice/controller/DeliveryControllerTest.java)

`POST /api/deliveries/{id}/accept`

Entrée · `@PathVariable Long id, @RequestHeader("Authorization") String authHeader`

Exemple · `POST $BASE_URL/api/deliveries/7/accept`

Réponse · 200 · `Delivery`

Contrôle · Tester une mission déjà attribuée.

## OP 47

**Faire évoluer sa mission** · D · [updateStatus](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/controller/DeliveryController.java) · [DeliveryControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/test/java/com/foodrescue/deliveryservice/controller/DeliveryControllerTest.java)

`PUT /api/deliveries/{id}/status`

Entrée · `@PathVariable Long id, @RequestParam DeliveryStatus status, @RequestHeader("Authorization") String authHeader`

Exemple · `PUT $BASE_URL/api/deliveries/7/status?status=PICKED_UP`

Réponse · 200 · `Delivery`

Extrait de réponse

~~~json
{
  "id": 7,
  "reservationId": 12,
  "status": "PICKED_UP"
}
~~~

Contrôle · Tester une transition interdite.

## OP 48

**Suivre la livraison liée** · C/M/A · [getDeliveryByReservationId](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/controller/DeliveryController.java) · [DeliveryControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/test/java/com/foodrescue/deliveryservice/controller/DeliveryControllerTest.java)

`GET /api/deliveries/reservation/{reservationId}`

Entrée · `@PathVariable Long reservationId, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `GET $BASE_URL/api/deliveries/reservation/12`

Réponse · 200 · `Delivery`

Contrôle · 403 tiers non concerné.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [Delivery.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/model/Delivery.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|reservationId|`Long`|—|
|consumerId|`String`|—|
|merchantId|`String`|—|
|driverId|`String`|—|
|status|`DeliveryStatus`|—|
|pickupAddress|`String`|—|
|deliveryAddress|`String`|—|
|pickupLatitude|`Double`|—|
|pickupLongitude|`Double`|—|
|deliveryLatitude|`Double`|—|
|deliveryLongitude|`Double`|—|
|deliveryFee|`BigDecimal`|—|
|createdAt|`LocalDateTime`|—|
|updatedAt|`LocalDateTime`|—|
|assignedAt|`LocalDateTime`|—|
|pickedUpAt|`LocalDateTime`|—|
|deliveredAt|`LocalDateTime`|—|

### [DeliveryDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/dto/DeliveryDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|reservationId|`Long`|—|
|consumerId|`String`|—|
|merchantId|`String`|—|
|driverId|`String`|—|
|status|`DeliveryStatus`|—|
|pickupAddress|`String`|—|
|deliveryAddress|`String`|—|
|pickupLatitude|`Double`|—|
|pickupLongitude|`Double`|—|
|deliveryLatitude|`Double`|—|
|deliveryLongitude|`Double`|—|
|deliveryFee|`BigDecimal`|—|
|createdAt|`LocalDateTime`|—|
|assignedAt|`LocalDateTime`|—|
|pickedUpAt|`LocalDateTime`|—|
|deliveredAt|`LocalDateTime`|—|

### [DeliveryEvent.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/dto/DeliveryEvent.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|reservationId|`Long`|—|
|consumerId|`String`|—|
|merchantId|`String`|—|
|pickupAddress|`String`|—|
|deliveryAddress|`String`|—|
|pickupLatitude|`Double`|—|
|pickupLongitude|`Double`|—|
|deliveryLatitude|`Double`|—|
|deliveryLongitude|`Double`|—|

### [ReservationDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/dto/ReservationDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|status|`String`|—|

### [DriverSyncEvent.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/dto/DriverSyncEvent.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|driverId|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|phone|`String`|—|
|vehicleType|`String`|—|
|isAvailable|`Boolean`|—|

[DeliveryStatus.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/delivery-service/src/main/java/com/foodrescue/deliveryservice/model/DeliveryStatus.java) ·  PENDING, ASSIGNED, PICKED_UP, DELIVERED, CANCELLED
