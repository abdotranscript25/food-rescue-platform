# SCRUM-41 — Validation fonctionnelle des API

**Dates de recette** 17 et 18 décembre 2026
**Ticket :** [SCRUM-41 — Documenter les API et les fonctionnalités métier](https://mouradelouatik04.atlassian.net/browse/SCRUM-41)
**Résultat :** recette locale réussie, documentation prête pour revue sous les réserves ci-dessous.

## 1. Périmètre et méthode

Le catalogue statique recense 60 couples méthode HTTP et chemin dans 7 services métier, à partir de la [référence GitHub](https://github.com/abdotranscript25/food-rescue-platform/tree/53e58da469fda4811022254016ff363051d6a0d3/). Les contrôles dynamiques ont ensuite été exécutés les 17 et 18 décembre 2026 avec les images Docker publiées, en environnement Docker Compose temporaire sur un poste local (Gateway sur 127.0.0.1, Eureka, PostgreSQL et RabbitMQ). Les services réellement utilisés pour chaque campagne et leurs identifiants d'image figurent dans les journaux.

Le 17 décembre, le scénario Payment et Delivery utilise un événement Stripe simulé localement. Le 18 décembre, une seconde campagne passe par Stripe Checkout en Sandbox. Les deux campagnes utilisent des données fictives et aucun débit réel.

Les exemples des fiches restent illustratifs. Les journaux attestent les statuts HTTP et les assertions du harnais de test, sans conserver les corps de réponse complets. Les journaux indiquent les identifiants des images. Leur correspondance exacte avec le commit Git reste à établir.

## 2. Bilan des campagnes retenues

| Campagne | Contrôles conformes | Preuve |
|---|---:|---|
| Auth et User | 16/16 | [Journal](preuves/scrum41e1333a7cc4-resultats.txt) |
| Product et Offer | 33/33 | [Journal](preuves/scrum4159699694d5-resultats.txt) |
| Reservation | 31/31 | [Journal](preuves/scrum41862ab34418-resultats.txt) |
| Review et Auth complémentaires | 30/30 | [Journal](preuves/scrum41d6435f33e3-resultats.txt) |
| User, Stock et retrait | 26/26 | [Journal](preuves/scrum418392af5a07-resultats.txt) |
| Payment et Delivery (final v2) | 36/36 | [Journal](preuves/scrum416d51dc7eb8-resultats.txt) |
| Stripe Checkout en Sandbox | 15/15 | [Journal](preuves/scrum416d2c1350a9-resultats.txt) |
| Administration locale | 21/21 | [Journal](preuves/scrum414726ad7adc-resultats.txt) |
| **Total retenu** | **208/208** | **100 % des contrôles prévus dans les huit campagnes retenues** |

La campagne Payment isolée est également réussie (16/16, [journal](preuves/scrum415b2a8d346f-resultats.txt)). Ses 16 contrôles ont été entièrement rejoués dans la campagne finale et ne sont comptés qu'une fois dans le total ci-dessus. Le cumul brut des neuf campagnes réussies donne 224 contrôles conformes. Les tentatives interrompues avant correction ne sont pas incluses dans ces totaux.

## 3. Correspondance avec le catalogue des opérations

Les 60 opérations du catalogue ont une observation fonctionnelle ou une observation de refus attendu. Ce périmètre comprend 4 opérations système vérifiées par les traces interservices (OP22, OP23, OP31, OP58). Il ne signifie pas que chaque variante, rôle et branche d'erreur a été testé.

| Opérations (numéros du catalogue) | Campagne | Niveau de preuve |
|---|---|---|
| OP1–4, OP8 | Auth et User | Session, ouverture, lecture, renouvellement et fermeture |
| OP5–7, OP9–10 | Review et Auth | MFA, changement de mot de passe et profil |
| OP11–21 | Product et Offer | Cycle de vie, lecture et publication d'offres |
| OP22–23 | User et Stock | Traces interservices et effets sur le stock |
| OP24–26 | Review et Auth | Avis, validation de note et moyenne |
| OP27 | Administration locale | HTTP 403 pour le consommateur et HTTP 200 pour ADMIN avec les deux profils attendus |
| OP28, OP30, OP33 | User et Stock | Lectures et modification du profil courant |
| OP29, OP32 | Auth et User | Consultation et modification de profil |
| OP31 | User et Stock | Trace interservices de création de profil |
| OP34 | Payment et Sandbox | HTTP 409 sur réservation annulée et HTTP 200 pour la création de session Checkout |
| OP35 et OP36 | Stripe Sandbox | Webhook HTTP 200 et paiement passé de PENDING à SUCCESS |
| OP37–43, OP49–50 | Product et Offer | cycle produit, image et validation |
| OP44–48 | Payment et Delivery | Missions disponibles, acceptation, récupération et livraison |
| OP51, OP54 | Administration locale | HTTP 403 puis 200 selon le rôle. Le filtre PENDING exclut la réservation annulée. |
| OP52–53, OP55–57, OP59 | Reservation | Historique, lecture, calcul des frais, création et annulation |
| OP58 | Payment et Delivery | HTTP 200 constaté dans les traces interservices |
| OP60 | User et Stock; Payment et Delivery | Clôture après retrait ou livraison |

Les 60 opérations ont au moins une observation positive, dont quatre par traces internes. Les contrôles incluent également les refus attendus.

## 4. Parcours final vérifié

La réservation de livraison démarre à PENDING. Le paiement fictif passe à SUCCESS, la réservation à CONFIRMED et une livraison est créée par RabbitMQ. Le livreur constate la mission disponible, l'accepte (ASSIGNED), la récupère (PICKED_UP) puis la livre (DELIVERED). La réservation est finalement lue à COMPLETED.

Une tentative précédente avait échoué au traitement du webhook (HTTP 500), ce qui bloquait les contrôles de livraison suivants. La version finale isole les appels du prestataire de la session navigateur. Lors de la nouvelle exécution, le webhook et la confirmation OP58 ont retourné HTTP 200. Le scénario a atteint 36/36 contrôles conformes et l'environnement temporaire a été retiré.

### Stripe Sandbox du 18 décembre

Le test de 15 MAD a reçu checkout.session.completed via Stripe CLI et la Gateway locale. OP35 et OP58 ont répondu HTTP 200. La réservation est passée à CONFIRMED avant que la lecture suivante du paiement affiche SUCCESS. Le laboratoire a ensuite été supprimé. Les 208 contrôles incluent les prérequis répétés entre campagnes.

### Droits administrateur du 18 décembre

Le test compare les mêmes routes avec deux rôles. Un consommateur reçoit trois refus HTTP 403. Un administrateur fictif créé dans la base Auth jetable et connecté par le mécanisme normal obtient trois réponses HTTP 200. Les contrôles vérifient le contenu des listes et le filtrage.

## 5. Ce qui reste hors preuve

- Paiement en production, remboursements et autres scénarios Stripe au-delà du paiement Sandbox réussi.
- Provisionnement ADMIN en environnement partagé. Le compte de recette était fictif et limité à la base temporaire.
- Recette sur K3s/Argo CD, WAF, accès réseau, frontend navigateur et notification par courriel. Les résultats Docker locaux ne prouvent pas ces comportements.
- Exhaustivité des schémas runtime, des variantes de réponse et des contrôles de propriété. Les fiches statiques documentent les structures lues dans le code et les exemples illustratifs.
- Rapprochement avec le contrat unique OpenAPI v1 ([SCRUM-46](https://mouradelouatik04.atlassian.net/browse/SCRUM-46), statut « À faire » lors de la consultation du 18 décembre 2026).
- Écarts issus de la lecture statique à examiner lors de cette coordination, dont la route Partner sans module associé identifié, les accès interservices du livreur et les chemins frontend sans correspondance littérale. La réussite du parcours Delivery valide la clôture observée, sans valider toutes les autorisations possibles.

## 6. Critères d'acceptation Jira

| Critère SCRUM-41 | État |
|---|---|
| Recensement des endpoints implémentés | 60 opérations recensées dans 7 services |
| Schémas de requêtes et réponses | Documentés dans les fiches; validation exhaustive du contrat restant à faire |
| Authentification et autorisations | Documentées; parcours session/MFA et refus sélectionnés vérifiés |
| Exemples fonctionnels | Parcours et exemples documentés; 208 contrôles conformes apportent des preuves d'exécution |
| Correspondance avec les API disponibles | Les 60 opérations ont une observation; les trois lectures ADMIN sont validées |

**Conclusion** la recette API locale planifiée est terminée avec succès. La documentation peut être présentée pour revue avec les limites indiquées. Les tests du cluster et l'alignement OpenAPI doivent être suivis séparément.
