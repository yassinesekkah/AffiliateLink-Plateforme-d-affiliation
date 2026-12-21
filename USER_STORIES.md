# AffiliateLink — Sprint 4, Brief 3

Rendre AffiliateLink configurable et observable avant l’ouverture de la bêta. Le brief fourni séparément, `affiliatelink-production-ready-features-6b23ab069ae1e297403999.pdf`, est la source des exigences. Les identifiants US9 à US15 prolongent les US1 à US8 du projet.

## Point de départ

- Le parcours participation → clic → postback → conversion → commission existe déjà. Les tableaux de bord métier et les événements d’arrêt des campagnes existent aussi.
- La [fenêtre d’attribution](src/main/java/com/affiliatelink/affiliate/service/ConversionService.java) est de 30 jours. La [fenêtre de facturation des clics](src/main/java/com/affiliatelink/affiliate/service/ClickService.java) est de 10 minutes. Le [quota existant](src/main/resources/application.properties) est configurable via `POSTBACK_REQUESTS_PER_MINUTE`, avec 5 requêtes par minute et par annonceur par défaut.
- Le [POM](pom.xml) utilise Java 17 et Spring Boot 4.1.2.

## Jour 1 — Configuration, sécurité et logs

### US9 — Configurer les règles métier

En tant qu’exploitant, je veux ajuster les règles de suivi et de postback pour pouvoir les adapter sans recompiler l’application.

- [x] Une classe `@ConfigurationProperties` validée regroupe les durées d’attribution et de facturation des clics, ainsi que le quota de postbacks par minute.
- [x] Les valeurs par défaut reproduisent les règles existantes. La variable `POSTBACK_REQUESTS_PER_MINUTE` reste utilisable.
- [x] Une surcharge de configuration change effectivement le comportement du service concerné. Une durée ou un quota invalide empêche le démarrage.

À expliquer en démo — le binding de `Duration`, le chargement et la validation des propriétés.

Scénarios HTTP vérifiés sur PostgreSQL Testcontainers, avec un démarrage aux valeurs par défaut et un démarrage avec les surcharges.

| Surcharge | Scénario | Résultat attendu |
|---|---|---|
| `--affiliate.attribution-window=10s` | Sur une campagne compatible, envoyer un postback pour un clic de plus de 10 secondes. Comparer avec le réglage de 30 jours et utiliser une commande différente pour chaque envoi. | HTTP 201 à 30 jours, HTTP 409 pour la fenêtre dépassée à 10 secondes. |
| `--affiliate.click-billing-window=5s` | Visiter le même lien neuf depuis la même IP trois fois. Les deux premières visites sont espacées de moins de 5 secondes. Attendre 6 secondes avant la troisième. | Trois redirections. Les lignes correspondantes dans `affiliate_clicks` portent `billable=true, false, true`. |
| `--affiliate.postback.requests-per-minute=2` | Envoyer un postback valide puis son replay deux fois, dans la même minute avec le même annonceur. | HTTP 201, 200, puis 429 avec `Retry-After`. |

### US10 — Démarrer le même JAR dans chaque environnement

En tant que développeur, je veux utiliser les profils `dev`, `test` et `prod` pour déployer le même JAR avec des réglages adaptés.

- [x] Le projet compile et les tests passent avec Spring Boot 4.1.2. La vérification complète a réussi avec 104 tests Surefire, 134 tests Failsafe et le contrôle JaCoCo.
- [x] Les trois profils sont activables à l’exécution. Les réglages communs et les surcharges de profil sont identifiables.
- [x] La configuration de déploiement fournit les secrets prod par variables d’environnement. Le démarrage prod échoue sans les clés requises, même en présence d’un fichier `.env` local.
- [x] Les fichiers suivis, l’index et l’historique Git disponible ont été examinés sans afficher les valeurs des secrets. Les identifiants fixes relevés correspondent à Docker Compose local ou aux fixtures de test. Aucun secret de production n’a été identifié par cette revue.

En local, lancer avec `--spring.profiles.active=dev` depuis la racine. Pour un JAR déjà construit, démarrer PostgreSQL séparément puis fournir les variables `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` et `SPRING_DATASOURCE_PASSWORD`. En production, fournir aussi `SPRING_PROFILES_ACTIVE=prod`, `JWT_SECRET` et `AFFILIATE_CLICK_IP_HASH_SECRET` dans l’environnement du processus.

À expliquer en démo — le profil actif, la priorité des sources et la provenance des secrets de production.

### US11 — Vérifier la santé et la version déployée

En tant qu’exploitant, je veux consulter la santé et la version de l’application pour vérifier un déploiement.

- [x] Actuator expose `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` et `/actuator/info`.
- [x] `info` fournit le nom, la description, la version du build, le contact et le développeur.
- [x] Les règles d’exposition et d’accès sont explicites. Un test vérifie les accès autorisés et refusés.

À expliquer en démo — la différence entre liveness et readiness, et l’origine de la version affichée.

### US12 — Comprendre les décisions via les logs

En tant que personne chargée du support, je veux retrouver les décisions métier d’un postback pour comprendre une conversion manquante.

- [x] Les logs structurés identifient les étapes utiles et les résultats métier. Ils couvrent notamment les acceptations, doublons, refus et limitations de postbacks.
- [x] Les logs et leurs champs structurés sont vérifiés sur des scénarios de démo. Les événements de postback excluent les données personnelles, les secrets, les tokens, les adresses IP et les payloads bruts.

À expliquer en démo — comment un code de raison permet de diagnostiquer un refus.

Dans la console ou `logs/affiliatelink.log`, filtrer les lignes JSON avec `event=postback`. Un événement expose `resultat`, le code `raison` pour un refus métier ou le délai `retry_after_seconds` pour une limitation.

## Jour 2 — Métriques, traces et Grafana

### US13 — Mesurer l’activité métier

En tant qu’exploitant, je veux suivre les volumes, les refus et les durées pour repérer un problème dans le parcours d’affiliation.

| Métrique | Type | Tags exigés |
|---|---|---|
| `affiliate.clics` | Counter | `facturable=true\|false` |
| `affiliate.postbacks` | Timer | `resultat=accepte\|doublon\|refuse` et `raison=CLIC_INCONNU\|AUTRE_MARQUE\|FENETRE_DEPASSEE\|TYPE_INCOMPATIBLE\|BUDGET_EPUISE\|AUCUNE` |
| `affiliate.postbacks.limites` | Counter | Aucun |
| `affiliate.commissions` | Counter | `modele=CPC\|CPL\|CPA` |
| `affiliate.commissions.decisions` | Counter | `decision=validee\|refusee` |
| `affiliate.campagnes.pauses` | Counter | `cause=budget_epuise\|advertiser_suspendu` |

- [x] Les six métriques respectent les noms, types et tags du tableau. Les valeurs des tags sont bornées. Les identifiants de clic, commande, utilisateur ou campagne sont exclus des tags.
- [x] Les limites renvoyées en HTTP 429 sont comptées au point de rejet. Un replay à contenu identique est compté comme `doublon` sans nouvelle commission.
- [x] `CPA_FIXED` et `CPA_PERCENT` produisent tous deux le tag `CPA`. Les créations, décisions et pauses comptées correspondent à des opérations effectivement enregistrées. Une pause manuelle est hors du compteur des pauses automatiques.
- [x] Les métriques HTTP, JVM et pool de connexions utilisent l’instrumentation fournie par Spring Boot.

Un `orderId` réutilisé avec un contenu différent est enregistré comme `refuse` et `raison=AUCUNE`. Les logs conservent le code `COMMANDE_INCOMPATIBLE`.

À expliquer en démo — un timer permet de suivre le nombre et la durée des traitements. Des tags à valeurs bornées limitent le nombre de séries.

En profil `dev`, consulter `/actuator/metrics` avec un jeton admin. Le détail d’une métrique accepte des filtres comme `/actuator/metrics/affiliate.postbacks?tag=resultat:refuse&tag=raison:FENETRE_DEPASSEE`. Comparer les mesures avant et après chaque scénario. Une série métier apparaît lors de son premier enregistrement.

### US14 — Relier un postback à sa trace et à ses logs

En tant que personne chargée du support, je veux ouvrir la trace d’un postback et accéder à ses logs pour voir où le traitement a abouti.

- [x] Une observation Micrometer suit le traitement d’un postback. Les traces sont exportées via OpenTelemetry et OTLP.
- [x] L’appender Logback OpenTelemetry exporte les logs via OTLP. Les logs produits dans le contexte de la requête portent la corrélation de trace.
- [x] Dans Grafana, la trace d’un postback accepté et celle d’un refus permettent chacune d’accéder aux logs correspondants.

À expliquer en démo — les étapes d’une trace, le rôle du `traceId` et le chemin de l’application vers Grafana.

Lancer `docker compose -f compose.observability.yaml up -d` et démarrer AffiliateLink avec le profil `dev`. Après un postback, relever son `traceId` dans `logs/affiliatelink.log`, chercher la trace dans **Grafana → Explore → Tempo**, puis sélectionner **Logs for this span** sur `affiliate.postback.process`.

### US15 — Suivre l’activité dans Grafana et préparer la démo

En tant qu’exploitant, je veux démarrer la stack d’observabilité avec Docker Compose et retrouver les signaux métier dans un tableau de bord.

- [x] La stack `grafana/otel-lgtm` démarre via Docker Compose et reçoit les métriques, traces et logs d’AffiliateLink.
- [x] Le dashboard couvre les six métriques, dont le volume, les résultats, les raisons de refus et la latence des postbacks.
- [x] La démo montre un clic facturable et un clic non facturable, un postback accepté, son replay, un refus et un HTTP 429. Les décisions de commission et les deux causes de pause automatique sont vérifiées.
- [x] `mvn clean verify` passe selon [TESTING.md](TESTING.md). Les collections existantes dans [postman/collections](postman/collections/) servent de base aux scénarios.

À expliquer en démo — partir d’un résultat visible dans Grafana, ouvrir la trace du scénario et retrouver la raison dans les logs.

Suivre le [guide de démo Grafana](observability/DEMO.md) pour lancer la stack, reproduire les scénarios et retrouver les résultats.

## Reprise dans une nouvelle session

1. Lire ce fichier et le PDF, puis vérifier `git status --short` pour repérer les travaux en cours.
2. Reprendre la première US ouverte dont les dépendances sont prêtes. Ordre proposé pour le jour 1 : US9 et US10 → US11 et US12. Pour le jour 2 : US13 et US14 → US15. Démarrer Compose tôt au jour 2 pour vérifier l’export au fur et à mesure.
3. Après une vérification, cocher les critères validés et ajouter ci-dessous les commandes exécutées, leurs résultats et le prochain point de reprise.

| Date | US | Travail et vérifications | Suite ou blocage |
|---|---|---|---|
| 2026-12-17 | US9–US15 | Brief lu et backlog initial rédigé. Implémentation et tests à faire pour ce sprint. | Reprendre par les propriétés métier et la mise à niveau Spring Boot. |
| 2026-12-17 | US9 | Les trois services lisent la configuration validée. `mvn test "-Dtest=AffiliatePropertiesTest,PostbackRateLimiterTest"` a exécuté 6 tests avec succès. | Exécuter les trois scénarios HTTP avec Docker Desktop démarré pour valider le comportement complet. |
| 2026-12-17 | US10 | Spring Boot 4.1.2, 103 tests Surefire réussis et JAR construit. Le même JAR a démarré en dev, test et prod avec PostgreSQL temporaire. Prod a refusé le démarrage sans clés dans l’environnement malgré un `.env` local. | Docker indisponible pour Failsafe. `.env` est ignoré et absent de l’historique Git accessible. Reprendre la vérification des autres fichiers suivis et lancer `mvn clean verify` avec Docker Desktop. |
| 2026-12-18 | US11 | Probes publiques, santé générale et informations réservées aux administrateurs. Test d’intégration ciblé réussi avec Testcontainers, ainsi que les 41 tests de `CampaignServiceTest`. | Commencer les logs structurés de l’US12. |
| 2026-12-18 | US12 | Logs ECS en console et fichier. `mvn verify` a validé 103 tests Surefire, 133 tests Failsafe et le seuil JaCoCo. Les nouveaux scénarios vérifient les décisions postback, les raisons, le délai de limitation et l’absence des données de requête dans les événements. | Réutiliser les décisions métier pour les métriques de l’US13. |
| 2026-12-18 | US13 | Six métriques Micrometer, compteurs persistants déclenchés après commit et endpoint de lecture réservé aux admins en dev. `mvn verify` a validé 103 tests Surefire, 134 tests Failsafe et le seuil JaCoCo. | Relier les traces et les logs de postback dans l’US14. |
| 2026-12-18 | US14 | L’observation crée un span métier et l’appender Logback exporte les logs de postback en OTLP. Le collecteur LGTM a reçu les exports d’un HTTP 201 et d’un HTTP 404. La requête de corrélation de Grafana a retrouvé dans Loki le même identifiant de trace et de span que dans Tempo. `mvn verify` a validé 238 tests et le seuil JaCoCo. | Exporter les métriques vers Grafana et réaliser le dashboard de l’US15. |
| 2026-12-18 | US15 | Export OTLP des métriques en dev et dashboard Grafana provisionné. La démo automatisée a alimenté les huit panneaux et corrélé les postbacks 201 et 404 via Tempo et Loki. `mvn clean verify` a validé 238 tests et le seuil JaCoCo. | Rejouer la démo avec le guide Grafana. |
| 2026-12-21 | US9 | Deux exécutions ciblées ont validé les trois scénarios en HTTP sur PostgreSQL Testcontainers. Attribution `30d → 10s` : HTTP `201 → 409` pour un clic de 20 secondes. Facturation `10m → 5s` : trois HTTP 302, indicateurs `true, false, false → true, false, true`. Quota `5 → 2` : séquence `201, 200, 200 → 201, 200, 429` avec `Retry-After: 60` et une seule commission. Les six tests ciblés de configuration et limitation sont aussi passés. | Validation US9 terminée. |
| 2026-12-21 | US10 | Revue des fichiers suivis et indexés et de l’historique accessible depuis les références et reflogs. Contrôles par motifs de clés, jetons et identifiants, comparaison locale avec les secrets de `.env` et examen des résultats. Les seules valeurs fixes relevées sont celles de PostgreSQL et SonarQube locaux et des fixtures de test. `.env` est ignoré, absent des chemins de l’historique examiné et ses secrets actuels n’ont pas été retrouvés dans les fichiers analysés. | Aucun secret de production identifié pour rotation. |
