# product-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/config/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 37

**Créer un produit pour son commerce** · M/A · [createProduct](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`POST /api/products`

Entrée · `@Valid @RequestBody ProductRequest request, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `POST $BASE_URL/api/products`

~~~json
{
  "name": "Pain",
  "category": "Boulangerie",
  "merchantId": "00000000-0000-4000-8000-000000000001"
}
~~~

Réponse · 201 · `ProductResponse`

Extrait de réponse

~~~json
{
  "id": 3,
  "name": "Pain",
  "category": "Boulangerie"
}
~~~

Contrôle · 400 nom vide.

## OP 38

**Lister les produits** · Public · [getAllProducts](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`GET /api/products`

Entrée · `aucun paramètre`

Exemple · `GET $BASE_URL/api/products`

Réponse · 200 · `List<ProductResponse>` — tableau JSON, par exemple [] si vide

Contrôle · Tester un catalogue vide.

## OP 39

**Lister le catalogue du marchand** · Public · [getProductsByMerchant](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`GET /api/products/merchant/{merchantId}`

Entrée · `@PathVariable String merchantId`

Exemple · `GET $BASE_URL/api/products/merchant/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `List<ProductResponse>` — tableau JSON, par exemple [] si vide

Contrôle · Tester un marchand absent.

## OP 40

**Consulter le produit** · Public · [getProductById](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`GET /api/products/{id}`

Entrée · `@PathVariable Long id`

Exemple · `GET $BASE_URL/api/products/7`

Réponse · 200 · `ProductResponse`

Contrôle · Tester un identifiant absent.

## OP 41

**Filtrer par catégorie** · Public · [getProductsByCategory](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`GET /api/products/category/{category}`

Entrée · `@PathVariable String category`

Exemple · `GET $BASE_URL/api/products/category/Boulangerie`

Réponse · 200 · `List<ProductResponse>` — tableau JSON, par exemple [] si vide

Contrôle · Catégorie inconnue.

## OP 42

**Modifier le produit** · M/A · [updateProduct](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`PUT /api/products/{id}`

Entrée · `@PathVariable Long id, @Valid @RequestBody ProductRequest request, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `PUT $BASE_URL/api/products/7`

~~~json
{
  "name": "Pain",
  "category": "Boulangerie",
  "merchantId": "00000000-0000-4000-8000-000000000001"
}
~~~

Réponse · 200 · `ProductResponse`

Contrôle · 400 nom vide.

## OP 43

**Supprimer le produit** · M/A · [deleteProduct](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductController.java) · [ProductControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductControllerTest.java)

`DELETE /api/products/{id}`

Entrée · `@PathVariable Long id, Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `DELETE $BASE_URL/api/products/7`

Réponse · 204 · `sans corps`

Contrôle · Tester un produit hors propriété.

## OP 49

**Stocker une image PNG ou JPEG** · M/A · [upload](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductImageController.java) · [ProductImageControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductImageControllerTest.java)

`POST /api/products/images`

Entrée · `@RequestParam("file") MultipartFile file, Authentication authentication`

Exemple · `POST $BASE_URL/api/products/images` avec multipart/form-data, champ file contenant test.png

Réponse · 201 · `Map<String, String>` — `{"url":"/api/products/images/test.png"}`

Contrôle · Tester un fichier vide.

## OP 50

**Lire les octets de l’image** · Public · [get](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/controller/ProductImageController.java) · [ProductImageControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/test/java/com/foodrescue/productservice/controller/ProductImageControllerTest.java)

`GET /api/products/images/{filename}`

Entrée · `@PathVariable String filename`

Exemple · `GET $BASE_URL/api/products/images/test.png`

Réponse · 200 · `byte[]` — type de l’image lue

Contrôle · Tester un fichier absent.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [ProductRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/dto/ProductRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|name|`String`|Non blanc|
|category|`String`|—|
|description|`String`|—|
|imageUrl|`String`|—|
|allergens|`String`|—|
|isPerishable|`Boolean`|true|
|merchantId|`String`|—|

### [ProductResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/product-service/src/main/java/com/foodrescue/productservice/dto/ProductResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`Long`|—|
|name|`String`|—|
|category|`String`|—|
|description|`String`|—|
|imageUrl|`String`|—|
|allergens|`String`|—|
|isPerishable|`Boolean`|—|
|merchantId|`String`|—|
|createdAt|`LocalDateTime`|—|
