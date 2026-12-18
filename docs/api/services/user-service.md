# user-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/security/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 27

**Lister tous les profils** · A/S · [getAllProfiles](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`GET /api/users/profiles`

Entrée · `Authentication authentication`

Exemple · `GET $BASE_URL/api/users/profiles`

Réponse · 200 · `List<UserProfileDto>` — tableau JSON, par exemple [] si vide

Contrôle · 403 sans privilège.

## OP 28

**Lister les commerçants** · C/M/D/A/S · [getMerchantProfiles](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`GET /api/users/profiles/merchants`

Entrée · `Authentication authentication`

Exemple · `GET $BASE_URL/api/users/profiles/merchants`

Réponse · 200 · `List<UserProfileDto>` — tableau JSON, par exemple [] si vide

Contrôle · Comparer les données publiques et privilégiées.

## OP 29

**Consulter un profil selon le demandeur** · C/M/D/A/S · [getProfileById](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`GET /api/users/profiles/{id}`

Entrée · `@PathVariable String id, Authentication authentication`

Exemple · `GET $BASE_URL/api/users/profiles/00000000-0000-4000-8000-000000000001`

Réponse · 200 · `UserProfileDto`

Extrait de réponse

~~~json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "firstName": "Lina",
  "city": "Rabat"
}
~~~

Contrôle · 404 absent.

## OP 30

**Rechercher son profil par courriel ou avec privilège** · C/M/D/A/S · [getProfileByEmail](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`GET /api/users/profiles/email/{email}`

Entrée · `@PathVariable String email, Authentication authentication`

Exemple · `GET $BASE_URL/api/users/profiles/email/test%40example.invalid`

Réponse · 200 · `UserProfileDto`

Contrôle · 403 autre compte.

## OP 31

**Synchroniser un profil depuis Auth** · S interne · [createProfile](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`POST /api/users/profiles`

Entrée · `@RequestBody UserProfileDto profileDto`

Exemple · `POST $BASE_URL/api/users/profiles`

~~~json
{
  "firstName": "Lina",
  "lastName": "Test",
  "email": "test@example.invalid",
  "role": "CONSUMER",
  "id": "00000000-0000-4000-8000-000000000001"
}
~~~

Réponse · 200 · `UserProfileDto`

Contrôle · Tester un rôle non système.

## OP 32

**Modifier son profil ou intervenir comme admin** · C/M/D/A · [updateProfile](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`PUT /api/users/profiles/{id}`

Entrée · `@PathVariable String id, @RequestBody UserProfileDto updatedData, Authentication authentication`

Exemple · `PUT $BASE_URL/api/users/profiles/00000000-0000-4000-8000-000000000001`

~~~json
{
  "firstName": "Lina",
  "lastName": "Test"
}
~~~

Réponse · 200 · `UserProfileDto`

Contrôle · 403 hors propriété.

## OP 33

**Modifier le profil courant** · C/M/D/A · [updateMyProfile](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/controller/UserProfileController.java) · [UserProfileControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/test/java/com/foodrescue/userservice/controller/UserProfileControllerTest.java)

`PUT /api/users/profiles/profile`

Entrée · `Authentication authentication, @RequestBody UserProfileDto updatedData`

Exemple · `PUT $BASE_URL/api/users/profiles/profile`

~~~json
{
  "firstName": "Lina",
  "lastName": "Test"
}
~~~

Réponse · 200 · `UserProfileDto`

Contrôle · Profil manquant.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

### [UserProfileDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/user-service/src/main/java/com/foodrescue/userservice/dto/UserProfileDto.java)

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
|role|`String`|—|
|vehicleType|`String`|—|
|isAvailable|`Boolean`|—|
|createdAt|`LocalDateTime`|—|
|updatedAt|`LocalDateTime`|—|
