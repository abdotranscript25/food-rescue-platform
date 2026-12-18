# offer-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/security/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 11

**Lister les offres** · Public · [getAllOffers](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers`

Entrée · `aucun paramètre`

Exemple · `GET $BASE_URL/api/offers`

Réponse · 200 · `List<OfferDto>` — tableau JSON, par exemple [] si vide

Contrôle · Contrôler la visibilité des brouillons.

## OP 12

**Lister les offres disponibles** · Public · [getAvailableOffers](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers/available`

Entrée · `aucun paramètre`

Exemple · `GET $BASE_URL/api/offers/available`

Réponse · 200 · `List<OfferDto>` — tableau JSON, par exemple [] si vide

Contrôle · Vérifier le retrait d’une offre épuisée.

## OP 13

**Filtrer les offres** · Public · [getOffersByStatus](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers/status/{status}`

Entrée · `@PathVariable OfferStatus status`

Exemple · `GET $BASE_URL/api/offers/status/AVAILABLE`

Réponse · 200 · `List<OfferDto>` — tableau JSON, par exemple [] si vide

Contrôle · 400 statut inconnu.

## OP 14

**Lister par marchand** · Public · [getOffersByMerchant](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers/merchant/{merchantId}`

Entrée · `@PathVariable String merchantId`

Exemple · `GET $BASE_URL/api/offers/merchant/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `List<OfferDto>` — tableau JSON, par exemple [] si vide

Contrôle · Marchand absent, vérifier la liste vide.

## OP 15

**Lire ses offres** · JWT requis · [getMyOffers](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers/my-offers`

Entrée · `@RequestHeader("Authorization") String authHeader`

Exemple · `GET $BASE_URL/api/offers/my-offers`

Réponse · 200 · `List<OfferDto>` — tableau JSON, par exemple [] si vide

Contrôle · 401 identité non résolue.

## OP 16

**Lire une offre** · Public · [getOfferById](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`GET /api/offers/{id}`

Entrée · `@PathVariable Long id`

Exemple · `GET $BASE_URL/api/offers/8`

Réponse · 200 · `OfferDto`

Contrôle · 404 offre introuvable.

## OP 17

**Créer une offre pour son commerce** · M/A · [createOffer](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`POST /api/offers`

Entrée · `@RequestBody OfferDto offerDto, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `POST $BASE_URL/api/offers`

~~~json
{
  "merchantId": "00000000-0000-4000-8000-000000000001",
  "productId": 7,
  "title": "Panier du soir",
  "originalPrice": 30,
  "discountedPrice": 15,
  "quantity": 2,
  "status": "DRAFT",
  "availableFrom": "2030-01-01T10:00:00",
  "expiresAt": "2030-01-01T20:00:00"
}
~~~

Réponse · 200 · `OfferDto`

Contrôle · 400 quantité non positive ou prix remisé trop élevé.

## OP 18

**Modifier une offre possédée** · M/A · [updateOffer](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`PUT /api/offers/{id}`

Entrée · `@PathVariable Long id, @RequestBody OfferDto offerDetails, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/offers/8`

~~~json
{
  "merchantId": "00000000-0000-4000-8000-000000000001",
  "productId": 7,
  "title": "Panier du soir",
  "originalPrice": 30,
  "discountedPrice": 15,
  "quantity": 2,
  "status": "DRAFT",
  "availableFrom": "2030-01-01T10:00:00",
  "expiresAt": "2030-01-01T20:00:00"
}
~~~

Réponse · 200 · `OfferDto`

Contrôle · 403 offre d’un autre marchand.

## OP 19

**Publier un brouillon** · M/A · [publishOffer](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`PUT /api/offers/{id}/publish`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/offers/8/publish`

Réponse · 200 · `OfferDto`

Extrait de réponse

~~~json
{
  "id": 8,
  "productId": 3,
  "status": "AVAILABLE",
  "remainingQuantity": 4
}
~~~

Contrôle · 400 état différent de DRAFT.

## OP 20

**Annuler une offre possédée** · M/A · [cancelOffer](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`PUT /api/offers/{id}/cancel`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/offers/8/cancel`

Réponse · 200 · `OfferDto`

Contrôle · 404 offre absente.

## OP 21

**Supprimer une offre possédée** · M/A · [deleteOffer](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`DELETE /api/offers/{id}`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `DELETE $BASE_URL/api/offers/8`

Réponse · 200 · `sans corps`

Contrôle · 403 hors propriété.

## OP 22

**Réserver des portions** · S interne · [decrementStock](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`PUT /api/offers/{id}/decrement`

Entrée · `@PathVariable Long id, @RequestParam Integer quantity`

Exemple · `PUT $BASE_URL/api/offers/8/decrement?quantity=1`

Réponse · 200 · `OfferDto`

Contrôle · 409 stock insuffisant.

## OP 23

**Restituer des portions** · S interne · [incrementStock](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/OfferController.java) · [OfferControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/OfferControllerTest.java)

`PUT /api/offers/{id}/increment`

Entrée · `@PathVariable Long id, @RequestParam Integer quantity`

Exemple · `PUT $BASE_URL/api/offers/8/increment?quantity=1`

Réponse · 200 · `OfferDto`

Contrôle · Tester une quantité non positive.

## OP 24

**Enregistrer une note de 1 à 5** · Session · [createReview](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/ReviewController.java) · [ReviewControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/ReviewControllerTest.java)

`POST /api/reviews`

Entrée · `@RequestBody ReviewDto reviewDto`

Exemple · `POST $BASE_URL/api/reviews`

~~~json
{
  "rating": 4,
  "clientId": "00000000-0000-4000-8000-000000000001",
  "merchantId": "00000000-0000-4000-8000-000000000002",
  "comment": "Bon accueil"
}
~~~

Réponse · 200 · `ReviewDto`

Contrôle · 400 sans corps hors plage.

## OP 25

**Lire les avis** · Session · [getReviewsByMerchant](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/ReviewController.java) · [ReviewControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/ReviewControllerTest.java)

`GET /api/reviews/merchant/{merchantId}`

Entrée · `@PathVariable String merchantId`

Exemple · `GET $BASE_URL/api/reviews/merchant/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `List<ReviewDto>` — tableau JSON, par exemple [] si vide

Contrôle · Tester un marchand sans avis.

## OP 26

**Calculer la note moyenne** · Session · [getAverageRating](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/controller/ReviewController.java) · [ReviewControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/test/java/com/foodrescue/offerservice/controller/ReviewControllerTest.java)

`GET /api/reviews/merchant/{merchantId}/average`

Entrée · `@PathVariable String merchantId`

Exemple · `GET $BASE_URL/api/reviews/merchant/00000000-0000-4000-8000-000000000001/average`

Réponse · 200 · `Double`

Extrait de réponse

~~~json
4.5
~~~

Contrôle · Vérifier le résultat sans avis.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [OfferDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/dto/OfferDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|productId|`Long`|—|
|product|`ProductResponseDto`|—|
|merchantId|`String`|—|
|title|`String`|—|
|description|`String`|—|
|imageUrl|`String`|—|
|originalPrice|`BigDecimal`|—|
|discountedPrice|`BigDecimal`|—|
|quantity|`Integer`|—|
|remainingQuantity|`Integer`|—|
|availableFrom|`LocalDateTime`|—|
|expiresAt|`LocalDateTime`|—|
|status|`OfferStatus`|—|

### [ReviewDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/dto/ReviewDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|rating|`Integer`|—|
|comment|`String`|—|
|clientId|`String`|—|
|merchantId|`String`|—|
|clientName|`String`|—|
|createdAt|`LocalDateTime`|—|

[OfferStatus.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/entity/OfferStatus.java) ·  DRAFT, PUBLISHED, AVAILABLE, SOLD_OUT, EXPIRED, CANCELLED

### [ProductResponseDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/dto/ProductResponseDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|name|`String`|—|
|category|`String`|—|
|description|`String`|—|
|imageUrl|`String`|—|

### [PartnerResponseDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/offer-service/src/main/java/com/foodrescue/offerservice/dto/PartnerResponseDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|userId|`Long`|—|
|companyName|`String`|—|
|category|`String`|—|
|status|`String`|—|
