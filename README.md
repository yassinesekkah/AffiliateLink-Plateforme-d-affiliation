# AffiliateLink

API REST de gestion de campagnes d’affiliation. Le projet distingue les annonceurs, qui publient leurs offres, des publishers, qui peuvent rechercher les offres correspondant à leur activité.

## Fonctionnalités

- Gestion des profils annonceurs et publishers.
- Gestion des offres et campagnes d’affiliation.
- Recherche d’offres avec filtres, pagination et tri.
- Validation des entrées et gestion centralisée des erreurs.

## Architecture

Le backend est organisé en monolithe modulaire avec Spring Modulith. Le module `profile` gère les profils et leur statut ; le module `offer` gère les offres et campagnes. Les modules communiquent par interfaces et événements métier. Par exemple, une suspension de profil peut entraîner la mise en pause de ses campagnes.

**Stack :** Java 17, Spring Boot, Spring Modulith, Spring Data JPA, PostgreSQL, Flyway, MapStruct et Maven.

## Déploiement

L’API de production est accessible sur [https://affiliate.ysekkah.dev](https://affiliate.ysekkah.dev).

```text
GitHub → Jenkins → Docker Hub
             │        │
             │ SSH    │ téléchargement de l’image
             ▼        ▼
           AWS EC2 · Docker Compose → Spring Boot → PostgreSQL
                                            ▲
              Client HTTPS → Nginx ─────────┘
```

GitHub héberge le code et le `Jenkinsfile`. Jenkins exécute les tests sur l’agent Windows `windows-docker` et publie l’image `sekkah/affiliatelink:build-<numéro>` sur Docker Hub. Il appelle ensuite le script de déploiement sur l’instance AWS EC2 via SSH. Sur EC2, Nginx termine TLS et transmet les requêtes à Spring Boot sur `127.0.0.1:8080`. Spring Boot utilise PostgreSQL sur le réseau Docker Compose.

### Lancement local avec Docker Compose

Installe Docker avec Docker Compose. Si `.env` n’existe pas, copie [`.env.example`](.env.example) vers `.env`, puis renseigne les trois secrets. Sous PowerShell, utilise `Copy-Item .env.example .env`. Pour les deux secrets applicatifs, génère séparément au moins 32 octets aléatoires encodés en Base64, par exemple avec `openssl rand -base64 32`.

| Variable | Utilisation |
| --- | --- |
| `POSTGRES_PASSWORD` | Mot de passe utilisé par PostgreSQL et transmis à Spring comme `SPRING_DATASOURCE_PASSWORD`. |
| `AFFILIATELINK_JWT_SECRET` | Secret de signature des JWT. |
| `AFFILIATE_CLICK_IP_HASH_SECRET` | Secret utilisé pour le hachage des adresses IP des clics. |
| `IMAGE_TAG` | Tag de l’image sur EC2. Le script l’écrit dans le `.env` du serveur après un déploiement réussi. |

Conserve les secrets dans le `.env` de chaque environnement. Les identifiants Docker Hub et la clé SSH sont gérés dans Jenkins Credentials.

```sh
docker compose -f compose.yaml up -d --build --wait
docker compose -f compose.yaml ps
curl -fsS http://127.0.0.1:8080/actuator/health/readiness
```

Le [Compose local](compose.yaml) construit `affiliatelink:local` et lance Spring Boot avec le profil `prod`. Il publie l’API sur la boucle locale et configure la connexion JDBC vers `jdbc:postgresql://postgres:5432/affiliatelink`. PostgreSQL 17 possède un healthcheck `pg_isready`. Compose attend que la base soit prête avant de démarrer `app`. Le healthcheck applicatif appelle `/actuator/health/readiness`, qui inclut `readinessState` et `db` dans cette configuration.

Les données PostgreSQL sont montées dans `/var/lib/postgresql/data` via le volume nommé `postgres_data`. Flyway applique les migrations au démarrage et Hibernate valide le schéma. Pour suivre les logs, utilise `docker compose -f compose.yaml logs -f app`. `docker compose -f compose.yaml down` conserve le volume. L’option `--volumes` le supprime avec les données. [Documentation Docker Compose](https://docs.docker.com/reference/cli/docker/compose/down/)

### Image Docker et pipeline Jenkins

Le [`Dockerfile`](Dockerfile) utilise deux étapes. Maven et JDK 17 préparent les dépendances et produisent le JAR. L’étape finale copie le JAR dans une image Eclipse Temurin JRE 17 et l’exécute avec l’utilisateur non-root `appuser`. Le dossier `/app/logs` appartient à cet utilisateur.

Le job `AffiliateLink-CI` charge le [`Jenkinsfile`](Jenkinsfile) depuis GitHub. Dans la configuration vérifiée, le job surveille `feature/docker-compose-local` via Poll SCM. Les étapes du pipeline sont les suivantes.

| Stage Jenkins | Action |
| --- | --- |
| `Checkout` | Récupère le code depuis GitHub. |
| `Build & Test` | Lance `mvn -B -ntp clean verify`. Surefire et Failsafe exécutent les tests, Testcontainers démarre PostgreSQL pour l’intégration et JaCoCo applique le seuil de couverture de 60 %. Jenkins publie les résultats JUnit et archive le rapport JaCoCo disponible. |
| `Archive JAR` | Archive le JAR et en calcule l’empreinte Jenkins. |
| `Build Docker Image` | Construit l’image avec le tag `sekkah/affiliatelink:build-<numéro>`. |
| `Push Docker Image` | Publie ce tag sur Docker Hub avec `dockerhub-credentials`, de type **Username with password**. Le jeton est fourni à Docker via un fichier de configuration temporaire, supprimé en fin d’étape. |
| `Deploy to AWS` | Utilise `aws-ssh`, de type **SSH Username with private key**, et transmet le tag du build au script sur EC2. |

Le déploiement suit automatiquement la publication réussie de l’image. Si les tests, la construction ou la publication échouent, Jenkins s’arrête avant le déploiement.

### Déploiement sur AWS EC2

1. Prépare sur EC2 le dossier `~/affiliatelink` du compte SSH, avec le Compose de production, le fichier `.env` et `deploy/deploy.sh` copié sous `~/affiliatelink/deploy.sh`. Le compte doit pouvoir utiliser Docker Compose et télécharger l’image depuis Docker Hub.
2. Configure le service `app` de production pour qu’il lise le tag fourni par le script, par exemple avec `image: sekkah/affiliatelink:${IMAGE_TAG}`. Le Compose versionné à la racine construit l’image locale `affiliatelink:local`. Le manifeste exact utilisé sur EC2 reste à ajouter au dépôt.
3. Enregistre la clé d’hôte EC2 dans `known_hosts` du compte exécutant l’agent Windows après avoir vérifié son empreinte. Jenkins impose `BatchMode=yes` et `StrictHostKeyChecking=yes`, puis exécute `bash ~/affiliatelink/deploy.sh build-<numéro>`.
4. Le script exporte `IMAGE_TAG`, télécharge `app` et le démarre avec Compose en attendant jusqu’à 120 secondes. Il interroge ensuite `http://127.0.0.1:8080/actuator/health/readiness`. Si le contrôle réussit, il enregistre `IMAGE_TAG` dans le `.env` du serveur. Une erreur dans le script fait échouer le stage Jenkins.

Le fichier `deploy/affiliatelink.service` permet de démarrer la stack au boot. L’unité `oneshot` s’exécute sous `ubuntu` dans `/home/ubuntu/affiliatelink`, après Docker et le réseau. Elle lance `docker compose up -d --wait` au démarrage et `docker compose stop` à l’arrêt. Pour l’installer sur EC2, place-la dans `/etc/systemd/system/`, puis exécute `sudo systemctl daemon-reload` et `sudo systemctl enable --now affiliatelink.service`.

### Nginx, HTTPS et contrôles

Le fichier `deploy/nginx.conf` déclare `affiliate.ysekkah.dev`, redirige le HTTP vers HTTPS et transmet les requêtes à `http://127.0.0.1:8080`. Il transmet aussi les en-têtes `Host`, `X-Real-IP`, `X-Forwarded-For` et `X-Forwarded-Proto`. Le bloc TLS attend les fichiers `fullchain.pem` et `privkey.pem` dans `/etc/letsencrypt/live/affiliate.ysekkah.dev/`, ainsi que les fichiers d’options gérés par Certbot.

Pour une installation neuve, fais pointer le DNS vers EC2, rends les ports HTTP et HTTPS accessibles et prépare le site HTTP dans Nginx. Génère ensuite le certificat avec `sudo certbot --nginx -d affiliate.ysekkah.dev`. Contrôle la configuration avec `sudo nginx -t` et le renouvellement avec `sudo certbot renew --dry-run`. [Documentation Certbot](https://eff-certbot.readthedocs.io/en/stable/using.html)

```sh
curl -I http://affiliate.ysekkah.dev/actuator/health/readiness
curl -fsS https://affiliate.ysekkah.dev/actuator/health/readiness
```

Le 25 décembre 2026, le test public a confirmé une redirection HTTP `301`, un certificat Let’s Encrypt valide et une réponse HTTPS `200` avec `{"status":"UP"}`. Le build Jenkins `#11` a publié puis déployé `build-11` avec succès.

### Vérification des cinq livrables

| Livrable | État constaté |
| --- | --- |
| [`Dockerfile`](Dockerfile) | Versionné. Construction multi-stage et exécution par `appuser`. |
| [`Jenkinsfile`](Jenkinsfile) | Versionné. Build, tests, publication Docker Hub et déploiement SSH observés dans le build `#11`. |
| `deploy/deploy.sh` | Présent dans le dossier de travail et syntaxe Bash vérifiée. Fichier encore non suivi par Git au moment de la vérification. |
| `deploy/affiliatelink.service` | Présent dans le dossier de travail et encore non suivi par Git. Activation de l’unité au démarrage d’EC2 à confirmer sur le serveur. |
| `deploy/nginx.conf` | Présent dans le dossier de travail et encore non suivi par Git. Redirection HTTP et certificat vérifiés publiquement. Renouvellement Certbot à confirmer sur EC2. |

Pour reproduire le déploiement à partir du dépôt, il reste à versionner les trois fichiers de `deploy/` et à fournir le Compose de production qui consomme `IMAGE_TAG`.

## Essayer l’API

Pour explorer la recherche d’offres, envoyer `GET /api/offres?page=0&size=10` à l’adresse indiquée au démarrage de Spring Boot. Selon la configuration de sécurité, utiliser un compte de test autorisé.

## Tests et qualité

```bash
./mvnw clean verify
```

Sous Windows : `.\mvnw.cmd clean verify`. Cette commande exécute les tests unitaires et d’intégration ; Testcontainers lance la base PostgreSQL de test et Flyway applique les migrations. Docker doit être démarré.

- [Guide des tests et de la couverture JaCoCo](TESTING.md)
- [Analyse de qualité avec SonarQube](SONARQUBE.md)
