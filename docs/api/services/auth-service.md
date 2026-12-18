# auth-service

[Inventaire](../README.md) · [Accès et erreurs](../authentification-et-erreurs.md) · [SecurityConfig.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/security/SecurityConfig.java) · [GlobalExceptionHandler.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/exception/GlobalExceptionHandler.java)

Chaque exemple suppose des données de test préchargées et une session du rôle indiqué. Remplacer les identifiants et dates. Sauf précision, utiliser JSON. Les signatures Java distinguent chemin, requête, corps et contexte injecté. Les réponses décrivent le comportement prévu dans le code. Les [observations de recette](../validation.md) détaillent les contrôles exécutés. Les exemples JSON de réponse sont des extraits illustratifs avec des valeurs fictives. Dans les tableaux, « — » indique qu’aucune contrainte n’est précisée ici. La nullabilité et les validations métier dépendent aussi du service.

## OP 1

**Créer un compte et synchroniser le profil** · Public · [register](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/register`

Entrée · `@RequestBody RegisterRequest request`

Exemple · `POST $BASE_URL/api/auth/register`

~~~json
{
  "firstName": "Lina",
  "lastName": "Test",
  "email": "test@example.invalid",
  "role": "CONSUMER",
  "password": "<SECRET_TEST>"
}
~~~

Réponse · 200 · `AuthResponse`

Extrait de réponse

~~~json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "email": "test@example.invalid",
  "role": "CONSUMER",
  "mfaRequired": false
}
~~~

Contrôle · 409 adresse déjà inscrite.

## OP 2

**Ouvrir une session ou demander le second facteur** · Public · [login](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/login`

Entrée · `@RequestBody LoginRequest request`

Exemple · `POST $BASE_URL/api/auth/login`

~~~json
{
  "email": "test@example.invalid",
  "password": "<SECRET_TEST>"
}
~~~

Réponse · 200 · `AuthResponse`

Contrôle · 429 limitation de fréquence.

[AuthService.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/service/AuthService.java) vérifie le blocage du compte puis les identifiants. Sans MFA, le contrôleur ajoute Set-Cookie et conserve le token dans AuthResponse. Avec MFA, aucun cookie de session nouveau à cette étape. Envoyer partialToken et code à OP 7. Les champs non alimentés sont représentés ici par null, leur sérialisation reste à vérifier.

~~~json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "firstName": "Lina",
  "lastName": "Test",
  "email": "test@example.invalid",
  "role": "CONSUMER",
  "token": "<MASQUÉ>",
  "partialToken": null,
  "mfaRequired": false
}
~~~

~~~json
{
  "id": "00000000-0000-4000-8000-000000000001",
  "firstName": "Lina",
  "lastName": "Test",
  "email": "test@example.invalid",
  "role": "CONSUMER",
  "token": null,
  "partialToken": "<MASQUÉ>",
  "mfaRequired": true
}
~~~

Un corps JSON illisible déclenche le gestionnaire Auth.

~~~json
{
  "timestamp": "2030-01-01T10:00:00",
  "status": 400,
  "message": "Requête invalide : le format des données envoyées est incorrect."
}
~~~

## OP 3

**Expirer le cookie jwt** · Public · [logout](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/logout`

Entrée · `aucun paramètre`

Exemple · `POST $BASE_URL/api/auth/logout`

Réponse · 204 · `sans corps`

Contrôle · Vérifier la suppression même sans session.

## OP 4

**Lire son identité Auth** · Session · [getCurrentUser](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`GET /api/auth/me`

Entrée · `Authentication authentication`

Exemple · `GET $BASE_URL/api/auth/me`

Réponse · 200 · `UserDto`

Contrôle · Session absente.

## OP 5

**Initialiser le second facteur** · Session · [mfaSetup](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/mfa/setup`

Entrée · `Authentication authentication`

Exemple · `POST $BASE_URL/api/auth/mfa/setup`

Réponse · 200 · `MfaSetupResponse`

Contrôle · MFA déjà active.

## OP 6

**Activer la MFA avec le code initial** · Session · [mfaVerify](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/mfa/verify`

Entrée · `Authentication authentication, @RequestBody MfaVerifyRequest request`

Exemple · `POST $BASE_URL/api/auth/mfa/verify`

~~~json
{
  "code": "<CODE_6_CHIFFRES>"
}
~~~

Réponse · 200 · `sans corps`

Contrôle · Code erroné.

## OP 7

**Terminer le défi de connexion** · Public · [mfaValidate](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/mfa/validate`

Entrée · `@RequestBody MfaValidateRequest request`

Exemple · `POST $BASE_URL/api/auth/mfa/validate`

~~~json
{
  "partialToken": "<JETON_PARTIEL>",
  "code": "<CODE_6_CHIFFRES>"
}
~~~

Réponse · 200 · `AuthResponse`

Contrôle · Jeton partiel expiré.

## OP 8

**Renouveler le cookie** · Session · [refresh](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`POST /api/auth/refresh`

Entrée · `Authentication authentication, @RequestHeader(value = "Authorization", required = false) String authHeader`

Exemple · `POST $BASE_URL/api/auth/refresh`

Réponse · 204 · `sans corps`

Contrôle · 401 session expirée.

## OP 9

**Remplacer son mot de passe** · Session · [updatePassword](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`PUT /api/auth/update-password`

Entrée · `Authentication authentication, @RequestBody UpdatePasswordRequest request`

Exemple · `PUT $BASE_URL/api/auth/update-password`

~~~json
{
  "oldPassword": "<ANCIEN>",
  "newPassword": "<NOUVEAU>"
}
~~~

Réponse · 200 · `texte`

Contrôle · Ancien mot de passe incorrect.

## OP 10

**Modifier ses données Auth** · Session · [updateProfile](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/controller/AuthController.java) · [AuthControllerTest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/test/java/com/foodrescue/authservice/controller/AuthControllerTest.java)

`PUT /api/auth/update-profile`

Entrée · `Authentication authentication, @RequestBody UpdateProfileRequest request`

Exemple · `PUT $BASE_URL/api/auth/update-profile`

~~~json
{
  "firstName": "Lina",
  "lastName": "Test"
}
~~~

Réponse · 200 · `texte`

Contrôle · Vérifier la cohérence avec le profil User.

## Champs et types

Types déclarés côté Java. Long et Integer sont entiers, Double et BigDecimal numériques, LocalDateTime correspond à une date et heure locale sans fuseau. Les types objets peuvent être nuls en Java. Une absence de contrainte déclarative ne garantit pas que le métier accepte une omission. Les noms JSON, valeurs nulles et formats restent à comparer aux réponses réelles.

[Role.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/entity/Role.java) ·  CONSUMER, MERCHANT, DRIVER, ADMIN

### [UserDto.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/UserDto.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|email|`String`|—|
|phone|`String`|—|
|role|`Role`|—|
|status|`UserStatus`|—|
|createdAt|`LocalDateTime`|—|
|mfaEnabled|`boolean`|—|

### [AuthResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/AuthResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`String`|—|
|token|`String`|—|
|partialToken|`String`|—|
|email|`String`|—|
|role|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|mfaRequired|`boolean`|—|

### [LoginRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/LoginRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|email|`String`|—|
|password|`String`|—|

[UserStatus.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/entity/UserStatus.java) ·  ACTIVE, INACTIVE, SUSPENDED

### [RegisterRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/RegisterRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|firstName|`String`|Requis à l’inscription|
|lastName|`String`|Requis à l’inscription|
|email|`String`|Requis à l’inscription|
|password|`String`|Requis à l’inscription|
|role|`Role`|—|
|phone|`String`|—|
|address|`String`|—|
|city|`String`|—|
|vehicleType|`String`|—|

### [MfaSetupResponse.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/MfaSetupResponse.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|qrCodeImage|`String`|—|
|otpauthUri|`String`|—|
|secret|`String`|—|

### [MfaVerifyRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/MfaVerifyRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|code|`String`|—|

### [UserProfileRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/UserProfileRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|id|`String`|—|
|firstName|`String`|—|
|lastName|`String`|—|
|email|`String`|—|
|phone|`String`|—|
|address|`String`|—|
|city|`String`|—|
|role|`String`|—|
|vehicleType|`String`|—|
|isAvailable|`Boolean`|—|

### [UpdateEmailRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/UpdateEmailRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|newEmail|`String`|—|

### [MfaValidateRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/MfaValidateRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|partialToken|`String`|—|
|code|`String`|—|

### [UpdateProfileRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/UpdateProfileRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|firstName|`String`|—|
|lastName|`String`|—|

### [UpdatePasswordRequest.java](https://github.com/abdotranscript25/food-rescue-platform/blob/53e58da469fda4811022254016ff363051d6a0d3/auth-service/src/main/java/com/foodrescue/authservice/dto/UpdatePasswordRequest.java)

|Champ|Type|Contrainte ou valeur initiale|
|---|---|---|
|oldPassword|`String`|—|
|newPassword|`String`|—|
