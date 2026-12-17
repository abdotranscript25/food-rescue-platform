# ADR-001 — Stratégie de déploiement de Food Rescue Platform

- Ticket : [SCRUM-34](https://mouradelouatik04.atlassian.net/browse/SCRUM-34)
- Responsable : Hiba Sidinou
- Date : 9 décembre 2026
- Révision du 16 décembre 2026 pour [SCRUM-59](https://mouradelouatik04.atlassian.net/browse/SCRUM-59). La [décision initiale](https://github.com/abdotranscript25/food-rescue-platform/pull/1) a été fusionnée. Cette révision documente les choix confirmés pour les agents et PostgreSQL. Les tests sur trois nœuds restent à réaliser.
- Référence vérifiée sur le [dépôt officiel](https://github.com/abdotranscript25/food-rescue-platform/tree/71f567cecaa9446783656f89bd98a846affed515) à la révision `71f567cecaa9446783656f89bd98a846affed515`.
- Référence expérimentale historique : `d1b5e4c067ab48d6bf37abe7f48cf960dd9e8b33` (mesures antérieures à cette actualisation). Les mesures historiques ne décrivent pas les 18 composants actuels.

## 1. Contexte et contraintes

Food Rescue Platform est une application distribuée Spring Boot / React, PostgreSQL et RabbitMQ. Le développement local utilise Docker Compose. L'équipe OPS comprend trois membres disposant de machines personnelles, de 15,8 à 32 Gio de RAM selon les caractéristiques communiquées. La solution doit rester auto-hébergée, reproductible, sans dépendance à une offre cloud payante, et démontrer GitOps, isolation réseau, sécurité HTTP, persistance et observabilité. Elle vise un environnement académique de test/démonstration et non une production à SLA garanti.

## 2. Options étudiées

| Option | Coûts / ressources | Exploitation et disponibilité | Décision |
|---|---|---|---|
| Compose sur un PC local | Pas de location ; RAM et CPU d'un seul PC | Très simple ; SPOF ; orchestration et convergence GitOps à ajouter | Conservé pour le développement |
| VPS + Compose | Location récurrente et capacité à dimensionner | Accès distant plus stable ; un VPS reste un SPOF | Non retenu, solution de repli si budget validé |
| Cloud / Kubernetes managé | Facturation calcul, stockage, réseau et éventuellement contrôle | Services managés, complexité IAM et quotas ; HA selon offre | Non retenu (contrainte budgétaire) |
| Kubernetes standard auto-hébergé | Pas de location ; coûts matériels/énergie | Orchestration complète, davantage d'administration | Non retenu pour le périmètre académique |
| K3s single-node | Une VM ; faible complexité | Bon bootstrap, concurrence de tous les workloads sur un seul hôte | Étape de bootstrap uniquement |
| K3s, 1 server + 2 agents sur trois PC | Ressources réparties ; pas de location sous réserve des conditions Tailscale | GitOps, scheduling, isolation ; dépendance au WAN et au server unique | Retenu, sous réserve des tests réseau et ressources |

Les catégories hébergement (local/VPS/cloud) et orchestration (Compose/Kubernetes) sont orthogonales. Aucun tarif fournisseur n'a été chiffré ; le coût d'abonnement à l'infrastructure retenue est visé à zéro, hors matériel, énergie et Internet existants. Vérifier les conditions d'usage Tailscale pour les trois membres.

## 3. Inventaire par environnement

| Périmètre | Décompte | Usage |
|---|---|---|
| Benchmark historique | 14 conteneurs | Mesures au repos avant Payment et Delivery |
| Docker Compose | 18 conteneurs | 10 Java, 7 instances PostgreSQL et RabbitMQ, hors React et supervision |
| Cible K3s | 13 charges de travail | 11 Deployments prévus, dont React, et 2 StatefulSets. Le Job d’initialisation et les outils OPS sont exclus. |

Pour la recette de SCRUM-37, contrôler les fonctionnalités et les sept bases individuellement. Le nombre de pods varie pendant les mises à jour. Les identifiants `postgres-*` du tableau suivant appartiennent à Compose. Utiliser les adresses de la section 4 sur K3s.

### Environnement Docker Compose

Le Compose principal officiel contient 18 composants (10 applications Java dont Eureka, 7 instances PostgreSQL, 1 broker). Le frontend React/Vite est hors Compose. Le Compose de monitoring séparé ajoute Prometheus et Grafana : 20 conteneurs si les deux compositions sont lancées, hors frontend. Les composants d'exploitation ne sont pas des microservices métier.

| Service Compose | Port interne | Dépendances établies par Compose/configurations/clients |
|---|---:|---|
| eureka-server (module discovery-service) | 8761 | Aucune dépendance métier |
| api-gateway | 8080 | Eureka ; auth, offer, reservation, user, product, payment, delivery ; route Partner à vérifier |
| offer-service | 8081 | Eureka ; postgres-offers ; product ; PartnerClient en localhost:8086 à vérifier |
| reservation-service | 8082 | Eureka ; postgres-reservations ; offer, user ; RabbitMQ |
| auth-service | 8083 | Eureka ; postgres-auth ; user (création de profil) |
| user-service | 8084 | Eureka ; postgres-users ; RabbitMQ (synchronisation profils livreur) |
| notification-service | 8085 | Eureka ; RabbitMQ ; SMTP Gmail TCP 587 STARTTLS |
| product-service | 8087 | Eureka ; postgres-products |
| payment-service | 8086 | Eureka ; postgres-payments ; offer, reservation, user (Feign) ; RabbitMQ (demande de livraison) ; Stripe Checkout et webhook |
| delivery-service | 8088 | Eureka ; postgres-deliveries ; reservation (Feign) ; RabbitMQ (livraisons et profils livreurs) |
| postgres-offers | 5432 | Volume postgres-offers-data |
| postgres-reservations | 5432 | Volume postgres-reservations-data |
| postgres-auth | 5432 | Volume postgres-auth-data |
| postgres-users | 5432 | Volume postgres-users-data |
| postgres-products | 5432 | Volume postgres-products-data |
| postgres-payments | 5432 | Volume postgres-payments-data |
| postgres-deliveries | 5432 | Volume postgres-deliveries-data |
| rabbitmq | 5672, 15672 (admin) | Volume rabbitmq-data ; notifications, événements de paiement/livraison et synchronisation livreur ; bindings à confirmer |
| frontend (hors Compose) | À définir : serveur statique HTTP | API Gateway via entrée HTTPS, cookies withCredentials |

Sources : [Compose](https://github.com/abdotranscript25/food-rescue-platform/blob/afae56f9f41fcff7cc737f20ce08227e55330b2a/docker-compose.yml), [Compose monitoring](https://github.com/abdotranscript25/food-rescue-platform/blob/afae56f9f41fcff7cc737f20ce08227e55330b2a/docker-compose.monitoring.yml), configurations `*/src/main/resources/application.yaml`, clients Feign, configurations RabbitMQ, `food-rescue-frontend/src/api/axiosClient.ts` et dix modules Maven. Matrice statique, à confirmer par tests. Le dépôt ne contient pas de partner-service ; PartnerClient vise toujours localhost:8086, désormais aussi le port de Payment. Ne pas rediriger arbitrairement ce client vers Payment. Clarifier le contrat et la route avec les développeurs.

## 4. Architecture cible

```mermaid
flowchart TD
  U[Utilisateur autorisé] -->|HTTPS| W[WAF à valider]
  W --> I[Ingress interne / Traefik ClusterIP]
  I -->|/| F[Frontend React]
  I -->|/api| G[API Gateway]
  subgraph K[Cluster K3s / Cilium]
    subgraph S[k3s-1 — Mounir — Server]
      CP[Control plane + SQLite]
      DB[PostgreSQL unique · 7 bases · 10 Gi]
      MQ[RabbitMQ · 2 Gi]
    end
    subgraph A["Agents · k3s-2 Hiba et k3s-3 Malak"]
      W
      I
      F
      G
      M[8 services métier]
      M -->|Product uniquement| V[PVC product-uploads · 2 Gi proposés]
      E[Eureka initial]
      AR[Argo CD / observabilité — placement à mesurer]
    end
    G --> M
    G --> E
    M --> E
    M --> DB
    M --> MQ
  end
  Git[GitHub — manifests] --> AR
  Reg[Docker Hub — images immuables] --> K
```

Mounir héberge le serveur `k3s-1`. Hiba prépare `k3s-2` et Malak `k3s-3`, conformément au [guide proposé dans la PR 66](https://github.com/abdotranscript25/food-rescue-platform/pull/66). Chaque VM utilise Tailscale. Les StatefulSets ciblent `foodrescue/role=infra` sur le serveur. Les applications ciblent `foodrescue/role=app` sur les deux agents. Vérifier ces labels après la jonction. Le scheduler choisit l’agent selon les ressources et les contraintes des volumes. Éviter de fixer Product à un nom de machine avant la création du volume.

### Réseau et CNI

- Tailscale installé **dans chaque VM Linux** ; trois identités de nœud distinctes ; IP Tailscale comme adresse de nœud K3s et certificat API compatible (`tls-san`). Pas d'exposition publique de TCP 6443. Accès inter-nœuds et administration limités par ACL et pare-feu.
- Le [modèle du serveur](../../infra/k3s/config-server.yaml.example) désactive Flannel, le contrôleur de politiques réseau K3s, kube-proxy et Traefik. Les [valeurs Cilium](../../infra/cilium/values.yaml) prévoient le remplacement de kube-proxy et Hubble. ServiceLB n’est pas explicitement désactivé dans ce modèle. Vérifier les Services exposés. Installer le contrôleur Traefik interne séparément et vérifier sa classe Ingress avec Malak avant d’activer les routes.
- Vérifier compatibilité kernel, versions K3s/Cilium/Helm, CIDR non chevauchants (LAN/VPN/pods/services), interface de tunnel Cilium, mode VXLAN proposé (UDP 8472 entre IP privées uniquement), MTU tenant compte de l'encapsulation Tailscale (MTU 1280 selon documentation) ; les valeurs exactes sont à établir au test. Ne pas supposer que le mode auto-détecté sélectionne la bonne interface.
- Tester `tailscale status`, `tailscale ping`, connexion API TCP 6443, latence, pertes, débit, direct vs DERP, pods inter-nœuds, DNS et transfert de messages/taille de réponse. Prévoir une session prolongée et une coupure/reconnexion contrôlée. Si instable, repli réseau local commun ou host-only (sur machine suffisamment dimensionnée) à valider ; ne pas mélanger les topologies sans revoir l'ADR.
- Cilium + Hubble Relay/UI et métriques Prometheus ; UI réservée à OPS. Policies default-deny ingress/egress dans namespaces applicatifs et infra, DNS et flux métiers explicites. Les règles L7 sur HTTP clair interne complètent, sans remplacer, l'autorisation applicative. Prévoir les flux de monitoring, Git/registry, API, probes et SMTP selon besoins et portée des règles. Déployer progressivement puis tester flux autorisés/interdits.

### Entrée HTTP(S) / WAF (choix proposé)

Comparer ModSecurity + OWASP CRS (images officielles reverse proxy Nginx/Apache, règles éprouvées) et Coraza + CRS (moteur Go, connecteurs Caddy/Envoy, intégration à tester). Retenir pour le prototype **ModSecurity + CRS, variante Nginx** sous réserve du POC Malak. Le WAF reverse proxy transmet à un contrôleur Traefik interne dédié (Service ClusterIP, chart versionné), qui route `/api` vers api-gateway et `/` vers frontend. Le WAF est le seul service d'entrée ; proposition d'exposition via hostPort 443 sur un agent désigné, filtré sur l'interface Tailscale, ou mécanisme équivalent validé. Ne pas exposer directement Traefik, Gateway, frontend ou les autres services. TLS terminé au WAF ; trafic HTTP interne contrôlé par Cilium (TLS interne à envisager). Pour les tests initiaux : domaine privé et certificat approuvé par les postes de test. L'accès Internet public n'est pas acquis : si exigé, valider un domaine et un mécanisme d'entrée public ne contournant jamais le WAF, ainsi que les autorisations. Tailscale ne fournit pas automatiquement une URL publique. Le webhook Stripe `/api/payments/webhook` nécessite une stratégie distincte : tests en mode Stripe test, livraison de webhooks de test via un mécanisme approuvé, puis entrée HTTPS publique via le WAF uniquement si nécessaire. Vérifier signature, idempotence, absence de contournement du WAF, délais et URLs de retour frontend (`app.frontend-url`). Ne pas utiliser de moyens de paiement réels ni exposer le cluster pour un simple benchmark.

WAF en détection pendant les tests contrôlés, puis blocage avant exposition finale. Tester login/MFA, JSON, requêtes métier normales, refus de requêtes représentatives malveillantes et absence de contournement. Règles CRS, exceptions minimales, journaux sans cookies/tokens et rollback versionnés. WAF ne remplace ni IAM ni CSRF.

### Contrats Kubernetes pour SCRUM-59

Les [namespaces déclarés](../../deploy/k8s/namespaces.yaml) sont `foodrescue-app`, `foodrescue-infra` et `monitoring`. Les emplacements du WAF et d’Argo CD restent à définir dans SCRUM-58 et SCRUM-60. Les noms ci-dessous supposent le domaine DNS `cluster.local`.

| Destination | Adresse interne | Clients |
|---|---|---|
| PostgreSQL | `postgres.foodrescue-infra.svc.cluster.local:5432` | Sept services du tableau ci-dessous |
| RabbitMQ | `rabbitmq.foodrescue-infra.svc.cluster.local:5672` | User, Reservation, Notification, Payment, Delivery |
| Eureka | `http://eureka-server:8761/eureka/` | Gateway et huit services métier dans `foodrescue-app` |
| Gateway | `api-gateway:8080` | Traefik via la route `/api` dans le namespace applicatif |

Les sept bases partagent une instance PostgreSQL afin de limiter le nombre de processus à exploiter sur le serveur de 8 Go. Chaque propriétaire dispose d’un rôle dédié. Le [Job d’initialisation](../../deploy/k8s/infra/postgres/postgres-init-job.yaml) définit les couples suivants.

| Service | Base | Rôle |
|---|---|---|
| offer-service | `foodrescue_offers` | `svc_offers` |
| reservation-service | `foodrescue_reservations` | `svc_reservations` |
| auth-service | `foodrescue_auth` | `svc_auth` |
| user-service | `foodrescue_users` | `svc_users` |
| product-service | `foodrescue_products` | `svc_products` |
| payment-service | `foodrescue_payments` | `svc_payments` |
| delivery-service | `foodrescue_deliveries` | `svc_deliveries` |

Exemple pour Auth • `SPRING_DATASOURCE_URL=jdbc:postgresql://postgres.foodrescue-infra.svc.cluster.local:5432/foodrescue_auth` et `SPRING_DATASOURCE_USERNAME=svc_auth`. Malak fournit le mot de passe via un Secret dans `foodrescue-app`. Chaque service reçoit uniquement ses propres clés. Les Secrets administratifs restent dans `foodrescue-infra`. Vérifier les droits effectifs, la somme des pools de connexions et la restauration indépendante de chaque base. L’isolation des droits reste à démontrer.

### Découverte : conserver Eureka puis migrer conditionnellement

Phase 1 : conserver Eureka ; configurer `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` et, si nécessaire, `EUREKA_URL` ; vérifier `prefer-ip-address`/adresses annoncées pour les pods. Phase 2 : dans un environnement de test, remplacer les URI gateway `lb://` par les DNS Services Kubernetes, désactiver le discovery locator, configurer les URLs des clients Feign (propriétés externes, sans `localhost`), vérifier les appels et droits, désactiver les clients Eureka et supprimer le serveur uniquement si tests fonctionnels/charge/rollback validés. Corriger PartnerClient et sa route avec les développeurs. La route de blocage de stock et le locator dynamique doivent faire l'objet de tests de non-contournement. Le DNS seul ne remplace pas automatiquement les mécanismes Spring Cloud.

### Sécurité des configurations

- ConfigMaps : endpoints, ports, profils Spring, origines autorisées, paramètres non sensibles ; Secret par service avec droits minimaux : JWT_SECRET, identifiants DB propres à chaque application, RabbitMQ utilisateur/vhost dédié (pas guest), MAIL_USERNAME (obligatoire pour Reservation et utilisé par Notification), MAIL_PASSWORD pour Notification, STRIPE_SECRET_KEY et STRIPE_WEBHOOK_SECRET pour Payment, STRIPE_PUBLISHABLE_KEY selon contrat client (clé publique non secrète), certificats si nécessaires. Utiliser Stripe en mode test et séparer les secrets de paiement des autres services. Aucun secret réel dans Git, images ou logs. Pour la démonstration : création hors Git par Malak (procédure et noms documentés), chiffrement des secrets K3s au repos, RBAC et rotation ; une solution GitOps chiffrée type SOPS/Sealed Secrets reste une évolution à décider. Les secrets GitHub Docker Hub restent séparés.
- Vérifier `JWT_SECRET` dans les configs Java et valeurs par défaut ; rotation de toute valeur réelle éventuellement versionnée. Vérifier et compléter `.env.example` pour couvrir les variables requises sans valeurs sensibles ; maintenir un inventaire par service. Le benchmark a confirmé que l’absence de MAIL_USERNAME empêche Reservation de démarrer (exit 1, corrigé par une valeur fictive en test). Vérifier `.gitignore` et historique (sans publier de secrets).
- API Gateway actuel autorise toutes les requêtes au niveau gateway et désactive CSRF ; services métier doivent assurer leurs contrôles. AuthController utilise désormais `app.cookie.secure` et `app.cookie.same-site` (variables COOKIE_SECURE et COOKIE_SAME_SITE, valeurs par défaut false et Lax dans le contrôleur). Activer Secure pour HTTPS et tester la politique SameSite. Prévoir HTTPS, Secure/HttpOnly/SameSite cohérents, protection CSRF adaptée à l'authentification cookie et tests d'autorisation ; CORS configurable via CORS_ALLOWED_ORIGINS (localhost par défaut) ; rate limiting et identifiant de requête ajoutés au gateway, à tester derrière le WAF. Ne pas exposer avant SCRUM-63. Frontend `axiosClient.ts` utilise `VITE_API_URL` ou localhost, avecCredentials. Préférer une URL relative de même origine (attention au fallback JavaScript si variable vide) et valider routes API ; Axios est désormais déclaré ; CI frontend build/lint intégrée. Image frontend et intégration HTTPS restent à réaliser. Aucun secret dans VITE_*.

### Persistance et sauvegardes

| Volume | Namespace | Taille demandée | Emplacement et responsabilité |
|---|---|---:|---|
| [PostgreSQL](../../deploy/k8s/infra/postgres/postgres.yaml) | `foodrescue-infra` | 10 Gi | Serveur, Mounir, SCRUM-62 |
| [RabbitMQ](../../deploy/k8s/infra/rabbitmq/rabbitmq.yaml) | `foodrescue-infra` | 2 Gi | Serveur, Mounir, SCRUM-62 |
| `product-uploads` | `foodrescue-app` | 2 Gi proposés | Agent de Product, Hiba, SCRUM-59 |

Les deux StatefulSets déclarent `local-path` et `ReadWriteOnce`. Hiba prévoit le même couple pour le PVC séparé de Product. Le budget cible atteint 14 Gi demandés sur deux disques, hors sauvegardes et supervision. Vérifier l’espace libre réel et le provisionnement sur les agents.

Monter `product-uploads` dans `/app/uploads`, selon le [Dockerfile](../../product-service/Dockerfile). Vérifier l’écriture avec UID/GID 10001. Prévoir une réplique et `Recreate` pour éviter deux écrivains pendant une mise à jour, avec interruption temporaire. Après attribution du volume local, le pod dépend de son agent. Tester l’envoi et la relecture d’une image après recréation du pod. Si l’agent est indisponible, prévoir une restauration depuis une copie hors machine.

Protéger les PVC des suppressions GitOps et vérifier la politique de récupération des PV. Tester sur données dédiées la restauration des sept bases, des fichiers Product, des définitions et messages durables RabbitMQ et du datastore K3s avec son jeton conservé hors Git. Mesurer RPO et RTO. Avant un retour arrière applicatif, vérifier la compatibilité du schéma et des fichiers.

### CI/CD et GitOps

État officiel observé au 12 décembre 2026 : GitHub Actions exécute Maven/tests/JaCoCo, SonarQube Quality Gate, Gitleaks et build/lint frontend (npm ci, audit npm informatif). Trivy filesystem et rapport image restent informatifs ; un second scan image bloque les CRITICAL corrigibles (ignore-unfixed, exceptions .trivyignore). Les dix images Java sont construites localement en PR ; login et publication Docker Hub abdo202 uniquement sur main hors PR, tags SHA et latest. Le job Docker dépend de build-test-analyze, mais pas explicitement du frontend ni de Gitleaks : gate global de publication à coordonner avec les développeurs. Aucun build/push d'image frontend constaté dans la matrice. Cible GitOps inchangée : références SHA/digest, PR manifests séparée, Argo CD pull, sync manuel puis auto-sync/self-heal après validation, prune sélectif et protection PVC. Rollback par revert Git et resynchronisation, sous réserve de compatibilité DB. Aucun accès cluster nécessaire à la CI de build. SCRUM-60 : configuration Argo CD.

### Observabilité

Prometheus + Grafana (métriques CPU/RAM/pods, erreurs, latence, redémarrages, broker, WAF, Cilium/Hubble) ; Loki single-binary pour le lab et Grafana Alloy pour collecter logs (Promtail EOL en mars 2026). Rétention initiale proposée 3–7 jours, à ajuster sur mesures. Alertes disponibilité, OOM, disque, erreurs et files RabbitMQ. Aucun endpoint d'admin public. Le dépôt officiel contient déjà un Compose Prometheus/Grafana et une configuration de scraping de neuf applications (hors Eureka). Neuf modules déclarent directement Actuator et Micrometer Prometheus ; discovery-service ne les déclare pas directement. Réutiliser ces configurations en les adaptant aux Services Kubernetes, vérifier les endpoints réellement accessibles et ajouter les probes startup/readiness/liveness ; ne pas confondre processus vivant et disponibilité métier. Metrics Server pour `kubectl top` (vérifier installation). SCRUM-38 et SCRUM-75.

## 5. Dimensionnement — inventaire et benchmark

### 5.1 Inventaire matériel communiqué par OPS

| Nœud / membre | Hôte | CPU physique | RAM hôte | Stockage libre hôte | VMware | OS invité |
|---|---|---|---:|---:|---|---|
| k3s-1 / Mounir | Windows 11 Home | i7-13700H (14 cœurs / 20 threads) | 16 Go | 91,31 Go | 26H1u1 | Ubuntu Server 24.04 LTS |
| k3s-2 / Hiba | Windows 10 | i7-1165G7 (4 cœurs / 8 threads) | 15,8 Go | 380,39 Go | 25.0.1 build 25219725 | Ubuntu Server 24.04 LTS prévu |
| k3s-3 / Malak | Windows 10 | i7-8650U (4 cœurs / 8 threads) | 32 Go | ~142 Go C+D, 28 Go C | 25H2u1 | Ubuntu Server 24.04 LTS |

| VM | Rôle | vCPU | RAM | Disque virtuel |
|---|---|---:|---:|---:|
| k3s-1 | Server, données | 4 | 8 Go | 50 Go |
| k3s-2 | Agent de Hiba | 4 | 8 Go | 60 Go |
| k3s-3 | Agent de Malak | 4 | 8 Go | 50 Go |
| Total brut | 3 VM distinctes | 12 | 24 Go | 160 Go |

Unités Go telles que communiquées ; vérifier capacité réelle en Gio, allocatable Kubernetes et espace libre de chaque VM. NAT VMware + Tailscale dans chaque VM. Malak : placer la VM sur D: si espace suffisant. Hiba : éviter Docker Desktop complet en parallèle avec la VM 8 Go. Windows 10 : vérifier couverture de mises à jour de sécurité. La configuration Hiba reste prévue, pas une VM testée.

### 5.2 Budget de la cible K3s

Les [84 relevés historiques](../benchmarks/benchmark-report.md) couvrent 14 conteneurs au repos. Leur maximum cumulé simultané était de 3 201,19 Mio. Aucun relevé ne valide la cible ci-dessous. Hypothèse de calcul pour SCRUM-59 • une réplique par application, hors pods temporaires, OPS, système et surcharge du cluster.

| Groupe | Nombre | RAM demandée / limite par pod | CPU demandé / limite par pod |
|---|---:|---:|---:|
| Eureka | 1 | 512 / 768 Mi | 100 / 1 000 m |
| Gateway, Notification, Reservation | 3 | 384 / 768 Mi | 100 / 1 000 m |
| Auth, User, Offer, Product, Payment, Delivery | 6 | 512 / 1 024 Mi | 100 / 1 000 m |
| React | 1 | 64 / 128 Mi | 50 / 250 m |
| PostgreSQL et RabbitMQ, valeurs déclarées | 2 | 256 / 1 024 Mi | 100 m / limite CPU non définie |

Les 11 applications totalisent **4 800 Mi et 1 050 mCPU demandés** avec des limites cumulées de 9 344 Mi et 10 250 mCPU. Avec les deux StatefulSets, les demandes passent à **5 312 Mi et 1 250 mCPU**. Les limites mémoire cumulées atteignent 11 392 Mi. Aucun plafond CPU global ne se déduit de ces manifests.

### 5.3 Placement et capacité

Sur le serveur, réserver les 512 Mi et 200 mCPU des données en plus de K3s, de Cilium, du système et du Job temporaire. Sur les deux agents, vérifier les 4 800 Mi et 1 050 mCPU applicatifs par rapport aux ressources allouables après prise en compte des outils OPS. Prévoir au moins la place d’une réplique supplémentaire du service mis à jour si le déploiement utilise un surge de 1. Vérifier séparément chaque agent, notamment celui qui porte les fichiers Product.

### 5.4 Vérifications avant déploiement

Depuis un poste OPS disposant du contexte de test et des droits de lecture appropriés, effectuer ces contrôles avec Mounir.

```sh
kubectl config current-context
kubectl get nodes -L foodrescue/role
kubectl get namespace foodrescue-app foodrescue-infra monitoring
kubectl get storageclass local-path
kubectl -n foodrescue-infra get statefulset,job,svc,pvc
kubectl get ingressclass
```

Attendre trois nœuds Ready avec les rôles prévus, deux StatefulSets disponibles, leurs PVC liés et le Job `postgres-init-databases` terminé. Vérifier la classe Ingress avant l’entrée HTTPS. Après création du PVC applicatif et planification de Product, contrôler `kubectl -n foodrescue-app get pvc product-uploads`. Tester DNS, neuf inscriptions Eureka, appels métier, persistance et consommation sous charge. Consigner les résultats avec les digests des images. Stripe reste en mode test.

## 6. Limites et risques

| Risque | Conséquence | Mesure proposée |
|---|---|---|
| Server unique hors ligne | Plus d'API/scheduling/convergence ; BDD et broker indisponibles | Sauvegardes hors machine ; restauration testée ; pas de revendication HA |
| Agent hors ligne | Pods affectés ; réallocation des stateless possible si control plane, capacité et tolérances OK | Répartir replicas compatibles ; tester perte de nœud ; pas de garantie zéro interruption |
| PC en veille, VPN/DERP/WAN instable, MTU | Latence, services injoignables | Tests prolongés, désactiver veille pendant lab, repli réseau local |
| Instance PostgreSQL commune | Les sept bases partagent les ressources et les interruptions | Surveiller connexions et saturation, sauvegarder et tester la restauration par base |
| Volumes locaux du serveur ou de Product | Indisponibilité si le nœud porteur est perdu | Copies hors machine et restauration vérifiée |
| WAF/entrée unique | Service inaccessible si nœud edge perdu | Procédure de redémarrage/réaffectation ; future redondance |
| Partner absent / URL locale (port Payment 8086) | Fonctionnalités potentiellement cassées | Arbitrage avec développeurs et tests |
| Stripe / webhook privé | Confirmation de paiement ou livraison indisponible | Mode test, signature, idempotence, stratégie d'accès WAF et URL de retour |
| Benchmark antérieur à Payment/Delivery | Sous-dimensionnement possible | Mesurer les 13 charges cibles et les outils OPS sur K3s |
| Secrets ou contrôle d'accès insuffisants | Fuite ou accès non autorisé | SCRUM-36/63, rotation, tests IAM/CSRF, pas d'exposition prématurée |
| latest / couverture partielle des gates | Release non reproductible ou vulnérable | CI bloquante, digests, PR GitOps |
| Ressources insuffisantes | OOM, contention, logs saturés | Mesurer, requests/limits, rétention courte, déploiement progressif |

Trois machines ne constituent pas un control plane HA : K3s avec SQLite sur un server reste un SPOF. Une évolution HA requerrait au moins trois servers etcd avec réseau privé fiable et faible latence, point API stable, stockage et entrée redondants. Tailscale sécurise le transport mais ne garantit pas la latence ni la disponibilité. Le self-healing des pods n'est pas la haute disponibilité des données.

## 7. Contrat d'implémentation et validation

Structure documentaire du livrable et structure d’implémentation proposée :

- `docs/adr/ADR-001-deployment-strategy.md` : présent ADR.
- `docs/benchmarks/benchmark-report.md` et quatre CSV : mesures et hypothèses ; résultats sans secrets.
- `docs/architecture/` : trois diagrammes Mermaid de référence.
- `infra/k3s/`, `infra/cilium/`, `infra/scripts/` et `docs/ops/` regroupent la configuration du cluster et les procédures de Mounir.
- `deploy/k8s/namespaces.yaml` et `deploy/k8s/infra/` définissent les namespaces, les données et leurs PVC.
- `deploy/k8s/apps/`, `deploy/k8s/argocd/` : manifests, applications, images (Hiba).
- `deploy/k8s/security/network-policies/`, `deploy/k8s/edge/` : WAF, ingress, policies (Malak avec Hiba).
- `deploy/k8s/monitoring/` : monitoring (Mounir).
- `.github/workflows/ci.yml`, Dockerfile frontend : coordination développeurs et OPS.

Dépendances Jira : SCRUM-34 fournit la décision de départ pour 35 (Mounir), 36 (Malak), 37 (Hiba). 72 et 73 (Mounir) couvrent réseau/Cilium ; 58 (Malak) WAF ; 60 (Hiba) Argo CD ; 63 (Malak) IAM ; 38/75 (Mounir) observabilité. Le single-node de SCRUM-35 correspond uniquement au bootstrap. Confirmer cette lecture avec l'équipe, sans modification Jira automatique.

Critères d'acceptation SCRUM-34 :
- [x] Comparaison documentée.
- [x] Architecture proposée et argumentée.
- [x] Prérequis et risques identifiés.
- [x] Inventaire matériel et benchmark historique annexés ; dimensionnement actualisé estimatif proposé.
- [ ] Mesurer les 13 charges de la cible K3s et valider les budgets avec OPS.
- [ ] Valider les choix et critères réseau Cilium/Tailscale, WAF et accès HTTPS privé ; tests de mise en œuvre suivis dans 58/72/73.
- [ ] Vérifier les neuf clients Eureka et clarifier Partner avec les développeurs.
- [x] Validation collective de la stratégie initiale confirmée par Hiba le 9 décembre 2026.
- [x] Fusion de la PR initiale #1. La présente révision reste à relire.

Preuves d'implémentation ultérieures : trois nœuds Ready, tests DNS/pod inter-nœuds et policies/Hubble, PVC et restauration, login/MFA et fonctions métier via WAF, refus et absence de bypass, GitOps sync/revert, monitoring et alertes. Ne pas fermer SCRUM-34 avant validation documentée de la stratégie et revue/merge du livrable selon le workflow de l’équipe. Aucun ticket n’a été modifié.

## 8. Références

- [K3s réseau](https://docs.k3s.io/networking/basic-network-options), [cluster distribué](https://docs.k3s.io/networking/distributed-multicloud), [HA etcd](https://docs.k3s.io/datastore/ha-embedded), [backup](https://docs.k3s.io/datastore/backup-restore)
- [Cilium sur K3s](https://docs.cilium.io/en/stable/installation/requirements-k3s/), [kube-proxy replacement](https://docs.cilium.io/en/stable/network/kubernetes/kubeproxy-free/), [Hubble](https://docs.cilium.io/en/stable/gettingstarted/hubble_setup/)
- [Tailscale types de connexion](https://tailscale.com/docs/reference/connection-types), [MTU / diagnostic](https://tailscale.com/docs/reference/troubleshooting/network-configuration/tcp-connection-two-devices)
- [ModSecurity CRS images](https://github.com/coreruleset/modsecurity-crs-docker), [Coraza connecteurs](https://www.coraza.io/connectors/)
- [Argo CD auto-sync](https://argo-cd.readthedocs.io/en/latest/user-guide/auto_sync/), [Grafana Alloy](https://grafana.com/docs/alloy/latest/collect/logs-in-kubernetes/)

## Historique de la décision

- 9 décembre 2026 — Choix collectif de K3s sur trois VM et maintien initial d’Eureka.
- 12 décembre 2026 — Intégration de Payment et Delivery dans l’inventaire Compose. Les données du benchmark sont conservées.
- 16 décembre 2026 — Attribution des agents confirmée, mutualisation PostgreSQL alignée sur SCRUM-62, mise à jour du DNS, des labels et des budgets. Le PVC Product est prévu dans SCRUM-59. Cette révision ne constitue pas une preuve de déploiement.
