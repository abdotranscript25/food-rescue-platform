# Installation et lancement local de Food Rescue (SCRUM-40)

Ce guide permet à un nouveau développeur de récupérer le projet et de le démarrer sur son poste avec
Docker Compose, puis de lancer le frontend. Le déploiement sur le cluster K3s est décrit à part
(`docs/ops/`). Les commandes sont données pour **Windows (PowerShell)**, avec l'équivalent Linux/macOS
quand il diffère.

## 1. Prérequis

| Outil | Version | Utilité |
|---|---|---|
| Git | récente | Cloner le dépôt |
| Docker Desktop (Windows/macOS) ou Docker Engine + Compose v2 (Linux) | Compose v2 (`docker compose`) | Base de données, RabbitMQ, Eureka et microservices |
| Node.js | 22 ou plus récent (22 dans la CI, guide testé aussi avec 24) | Frontend React/Vite |
| JDK | 21 (Temurin conseillé) | **Seulement** pour lancer un microservice hors Docker (section 7) |

Matériel : 16 Go de RAM conseillés. La pile complète (18 conteneurs) consomme environ 3,2 Go au repos
(mesuré lors du test du guide ; voir aussi `docs/benchmarks/benchmark-report.md`). Docker doit disposer
d'au moins 4 Go de mémoire, 6 Go conseillés : Docker Desktop → Settings → Resources, ou `memory=` dans
`%USERPROFILE%\.wslconfig` avec WSL2. Prévoir environ 6 Go de disque pour les images.

Vérifier :

```powershell
git --version
docker version
docker compose version
node --version
```

## 2. Récupérer le projet

```powershell
git clone https://github.com/abdotranscript25/food-rescue-platform.git
cd food-rescue-platform
```

Structure du dépôt :

```
api-gateway/  discovery-service/            # entrée de l'API (port 8080) et annuaire Eureka (8761)
auth-service/  user-service/  offer-service/  product-service/
reservation-service/  payment-service/  delivery-service/  notification-service/
food-rescue-frontend/                        # React + TypeScript + Vite (5173)
docker-compose.yml                           # pile locale complète (sans le frontend)
docker-compose.monitoring.yml                # Prometheus + Grafana (facultatif)
docker-compose.test.yml                      # bases et RabbitMQ pour les tests
monitoring/                                  # configuration Prometheus
deploy/  infra/  docs/ops/                   # déploiement K3s (équipe OPS)
.env.example                                 # modèle des variables d'environnement
```

## 3. Configurer les variables d'environnement

```powershell
Copy-Item .env.example .env
```

(Linux/macOS : `cp .env.example .env`.) Puis ouvrir `.env` et remplir au minimum `JWT_SECRET`,
`POSTGRES_PASSWORD` et `RABBITMQ_PASSWORD` avec des valeurs aléatoires :

```powershell
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

(Linux/macOS : `openssl rand -base64 48`.) Copier le résultat après `JWT_SECRET=`. Même commande, avec
`24` au lieu de `48`, pour `POSTGRES_PASSWORD` et `RABBITMQ_PASSWORD`.

| Variable | Obligatoire | Sans valeur |
|---|---|---|
| `JWT_SECRET` | Oui | Les services utilisent la clé par défaut du dépôt : à éviter même en local |
| `POSTGRES_PASSWORD`, `RABBITMQ_PASSWORD` | Oui | `docker compose` s'arrête avec le message « à définir dans .env » |
| `GRAFANA_ADMIN_PASSWORD` | Pour le monitoring local | `docker compose -f docker-compose.monitoring.yml` s'arrête |
| `STRIPE_SECRET_KEY`, `STRIPE_PUBLISHABLE_KEY` | Pour tester le paiement | Le paiement échoue. Clés **de test** Stripe uniquement (`sk_test_…`, `pk_test_…`) |
| `STRIPE_WEBHOOK_SECRET` | Pour les webhooks Stripe | Fourni par `stripe listen` (Stripe CLI) |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Pour envoyer des e-mails | Aucun e-mail envoyé. Compte Gmail + mot de passe d'application |
| `CORS_ALLOWED_ORIGINS`, `COOKIE_SECURE`, `COOKIE_SAME_SITE`, `RATE_LIMIT_AUTH_PER_MINUTE`, `APP_FRONTEND_URL` | Non | Valeurs par défaut adaptées au local (voir `.env.example`) |

Règles :

- `.env` est ignoré par Git. Ne jamais le commiter ni coller son contenu dans une PR, Jira ou une discussion.
- Le fichier `.env` doit exister : sans lui, `docker compose` s'arrête (`env file ... not found`).
- Aucun mot de passe n'est écrit dans les fichiers Compose ni dans les `application.yaml` : ils viennent
  tous de `.env`. Les ports sont publiés uniquement sur `127.0.0.1` : ils ne sont pas joignables depuis le
  réseau (Wi-Fi public, réseau de l'école).
- PostgreSQL, RabbitMQ et Grafana enregistrent leur mot de passe à la **première** création de leur volume.
  Changer la valeur dans `.env` ensuite ne suffit pas : repartir de zéro avec `docker compose down -v`
  (données locales supprimées). C'est aussi le cas après la mise à jour qui a retiré les anciens mots de
  passe `postgres` / `guest` du dépôt.

Frontend (facultatif, toutes les variables ont une valeur par défaut) : copier
`food-rescue-frontend/.env.example` en `food-rescue-frontend/.env.local` pour changer l'adresse de l'API
ou les délais de session. Aucun secret dans ce fichier : les variables `VITE_` sont visibles dans le navigateur.

## 4. Démarrer la pile

```powershell
docker compose pull
docker compose up -d
docker compose ps
```

- `pull` télécharge les 12 images (environ 6 Go) publiées sur Docker Hub (`abdo202/*`, PostgreSQL, RabbitMQ) ;
  le premier téléchargement prend plusieurs minutes (8 minutes lors du test du guide).
- Les services Java démarrent en 1 à 2 minutes. Tant que PostgreSQL ou Eureka ne sont pas prêts, un service
  peut redémarrer une ou deux fois (`restart: unless-stopped`) : c'est normal.

Puis le frontend, dans un second terminal :

```powershell
cd food-rescue-frontend
npm ci
npm run dev
```

## 5. Vérifier le bon fonctionnement

| Contrôle | Commande ou adresse | Attendu |
|---|---|---|
| Conteneurs | `docker compose ps` | 18 conteneurs `running` (aucun `restarting` après 3 minutes) |
| Annuaire Eureka | http://localhost:8761 | 9 services enregistrés (API-GATEWAY, AUTH-SERVICE, …) |
| API Gateway | `curl.exe http://localhost:8080/actuator/health` | `{"status":"UP"}` |
| Un service | `curl.exe http://localhost:8083/actuator/health` (auth) | `{"status":"UP"}` |
| RabbitMQ | http://localhost:15672 (`guest` / `RABBITMQ_PASSWORD`, local uniquement) | Console accessible |
| Frontend | http://localhost:5173 | Page d'accueil ; inscription puis connexion fonctionnent |

Ports locaux :

| Service | Port | Base PostgreSQL (port local) |
|---|---|---|
| discovery-service (Eureka) | 8761 | — |
| api-gateway | 8080 | — |
| offer-service | 8081 | foodrescue_offers (5432) |
| reservation-service | 8082 | foodrescue_reservations (5433) |
| auth-service | 8083 | foodrescue_auth (5434) |
| user-service | 8084 | foodrescue_users (5435) |
| notification-service | 8085 | — (RabbitMQ 5672) |
| payment-service | 8086 | foodrescue_payments (5438) |
| product-service | 8087 | foodrescue_products (5437) |
| delivery-service | 8088 | foodrescue_deliveries (5439) |
| frontend (Vite) | 5173 | — |

Le frontend appelle uniquement l'API Gateway (8080). Les ports des microservices servent au débogage.

Journaux d'un service : `docker compose logs -f auth-service` (Ctrl+C pour quitter).

## 6. Arrêter, redémarrer, réinitialiser

| Action | Commande | Données |
|---|---|---|
| Arrêter | `docker compose stop` | Conservées |
| Redémarrer | `docker compose start` | Conservées |
| Redémarrer un service | `docker compose restart offer-service` | Conservées |
| Supprimer les conteneurs | `docker compose down` | Conservées (volumes) |
| Repartir de zéro | `docker compose down -v` | **Bases, RabbitMQ et images de produits supprimées** |
| Mettre à jour les images | `docker compose pull` puis `docker compose up -d` | Conservées |

Le frontend s'arrête avec Ctrl+C dans son terminal.

## 7. Développer un microservice

### Tester son code dans Docker (aucun JDK nécessaire)

Les Dockerfiles compilent le service dans l'image. Construire l'image locale avec le nom utilisé par le
Compose, puis recréer le conteneur :

```powershell
docker build -t abdo202/offer-service:latest ./offer-service
docker compose up -d offer-service
```

L'image locale remplace celle de Docker Hub jusqu'au prochain `docker compose pull`.

### Lancer un service depuis le poste (JDK 21)

Arrêter son conteneur, puis le lancer avec Maven contre l'infrastructure du Compose :

```powershell
docker compose stop offer-service
cd offer-service
$env:JWT_SECRET = (Get-Content ..\.env | Select-String '^JWT_SECRET=').Line.Substring(11)
$env:SPRING_DATASOURCE_PASSWORD = (Get-Content ..\.env | Select-String '^POSTGRES_PASSWORD=').Line.Substring(18)
$env:SPRING_RABBITMQ_PASSWORD = (Get-Content ..\.env | Select-String '^RABBITMQ_PASSWORD=').Line.Substring(18)
.\mvnw.cmd spring-boot:run
```

(Linux/macOS : `export JWT_SECRET=... SPRING_DATASOURCE_PASSWORD=... SPRING_RABBITMQ_PASSWORD=...` puis
`./mvnw spring-boot:run`.) Sans variables, les services visent
`localhost` (Eureka 8761, bases sur leurs ports locaux) : vérifier dans `src/main/resources/application.yaml`
du service les variables à fournir (`SPRING_DATASOURCE_URL`, `SPRING_RABBITMQ_HOST`, …).

### Tests

```powershell
cd offer-service
.\mvnw.cmd test
```

Les tests utilisent H2 (profil `test`) et ne nécessitent pas la pile Docker. `docker-compose.test.yml`
fournit des bases et RabbitMQ séparés pour les tests d'intégration.

## 8. Monitoring local (facultatif)

```powershell
docker compose -f docker-compose.monitoring.yml up -d
```

Prometheus : http://localhost:9090 ; Grafana : http://localhost:3000 (compte `admin`, mot de passe
`GRAFANA_ADMIN_PASSWORD` de `.env`). Cette pile utilise le réseau du
Compose principal : démarrer d'abord `docker compose up -d`.

## 9. Différences avec le déploiement K3s

| Point | Local (Docker Compose) | Cluster K3s (équipe OPS) |
|---|---|---|
| Lancement | `docker compose up` sur un poste | 3 VM reliées par Tailscale, déploiement GitOps par Argo CD |
| Images | `abdo202/*:latest`, ou construites localement | Images référencées par digest (`@sha256:…`), jamais `latest` |
| Secrets | `.env` sur le poste | Secrets Kubernetes hors Git ; `JWT_SECRET` faible ou par défaut refusé au démarrage |
| Bases de données | 7 conteneurs PostgreSQL, compte `postgres` | Une instance, 7 bases, 7 comptes dédiés, sauvegarde quotidienne |
| Réseau | Ports publiés sur 127.0.0.1 | Aucun port publié ; Services internes uniquement, entrée par le WAF |
| Cookies | `COOKIE_SECURE=false` (HTTP) | HTTPS, `COOKIE_SECURE=true` |
| Frontend | Serveur Vite de développement | Image construite, servie derrière le WAF |

## 10. Dépannage

| Symptôme | Cause probable | Solution |
|---|---|---|
| `env file ... .env not found` | `.env` absent | Section 3 |
| `port is already allocated` ou `bind: An attempt was made to access a socket in a way forbidden` | Port déjà utilisé, souvent un PostgreSQL installé sur le poste (5432) | Section 11 : déplacer le port local avec `docker-compose.override.yml`, sans modifier le Compose |
| Un service redémarre en boucle | Base ou Eureka pas encore prêts, ou erreur de configuration | `docker compose logs <service>` ; attendre 2 minutes |
| Service absent d'Eureka | Démarrage en cours | Attendre ; vérifier `docker compose logs <service>` |
| Erreur CORS dans le navigateur | Frontend sur une autre adresse que `http://localhost:5173` | Ajouter l'adresse dans `CORS_ALLOWED_ORIGINS` (`.env`), puis `docker compose up -d api-gateway` |
| Connexion acceptée puis perdue | Cookie `Secure` en HTTP | `COOKIE_SECURE=false` en local |
| Paiement en erreur | Clés Stripe absentes | Renseigner les clés **de test** dans `.env` |
| Docker manque de mémoire | Limite Docker Desktop trop basse | Settings → Resources : au moins 6 Go |
| `toomanyrequests` pendant `pull` | Limite de téléchargement Docker Hub | Se connecter (`docker login`) ou réessayer plus tard |

## 11. Adapter un port sans modifier le Compose

Si un port est déjà pris sur le poste (cas fréquent : PostgreSQL installé sous Windows sur 5432), créer à la
racine un fichier `docker-compose.override.yml`. Docker Compose le lit automatiquement ; il est ignoré par Git
et ne doit pas être commité.

```yaml
services:
  postgres-offers:
    ports: !override
      - "127.0.0.1:55432:5432"
```

`!override` remplace la liste des ports au lieu de l'ajouter. Garder `127.0.0.1` devant le port. Puis :

```powershell
docker compose up -d
```

Seul l'accès depuis le poste change (ici `localhost:55432` pour un client SQL) : les services, dans le réseau
Docker, utilisent toujours `postgres-offers:5432`.

Pour identifier le programme qui occupe un port :

```powershell
Get-NetTCPConnection -LocalPort 5432 -State Listen | Select-Object LocalAddress, OwningProcess, @{n='Programme';e={(Get-Process -Id $_.OwningProcess).ProcessName}}
```
