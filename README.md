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

## Déploiement local avec Docker Compose

Installe Docker avec Docker Compose. Copie `.env.example` vers `.env` et renseigne les trois valeurs avant de démarrer. Sous PowerShell, utilise `Copy-Item .env.example .env` si tu n’as pas encore de `.env`.

| Variable | Rôle |
| --- | --- |
| `POSTGRES_PASSWORD` | Mot de passe partagé par PostgreSQL et la connexion Spring. |
| `AFFILIATELINK_JWT_SECRET` | Secret de signature des JWT. |
| `AFFILIATE_CLICK_IP_HASH_SECRET` | Secret utilisé pour le hachage des adresses IP des clics. |

Les deux secrets applicatifs doivent contenir chacun au moins 32 octets encodés en Base64. Exécute `openssl rand -base64 32` séparément pour chaque valeur.

```sh
docker compose up -d --build --wait
docker compose ps
```

L’API est accessible sur `http://127.0.0.1:8080`. Spring se connecte à PostgreSQL via `postgres:5432` sur le réseau Compose. Le port de PostgreSQL reste interne à ce réseau. L’endpoint `/actuator/health/readiness` vérifie que Spring et sa connexion à la base sont prêts.

`docker compose logs -f app` affiche les logs. `docker compose down` arrête les services et conserve les données dans le volume `postgres_data`.

## Essayer l’API

Pour explorer la recherche d’offres, envoyer `GET /api/offres?page=0&size=10` à l’adresse indiquée au démarrage de Spring Boot. Selon la configuration de sécurité, utiliser un compte de test autorisé.

## Tests et qualité

```bash
./mvnw clean verify
```

Sous Windows : `.\mvnw.cmd clean verify`. Cette commande exécute les tests unitaires et d’intégration ; Testcontainers lance la base PostgreSQL de test et Flyway applique les migrations. Docker doit être démarré.

- [Guide des tests et de la couverture JaCoCo](TESTING.md)
- [Analyse de qualité avec SonarQube](SONARQUBE.md)
