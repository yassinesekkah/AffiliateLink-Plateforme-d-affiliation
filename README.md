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

## Démarrage local

Prérequis : Java 17 et Docker avec Docker Compose. Le dépôt fournit le wrapper Maven.

```bash
git clone https://github.com/yassinesekkah/AffiliateLink-Plateforme-d-affiliation.git
cd AffiliateLink-Plateforme-d-affiliation
docker compose up -d postgres
./mvnw spring-boot:run
```

Sous Windows (PowerShell), remplacer la dernière ligne par `.\mvnw.cmd spring-boot:run`. Le fichier [compose.yaml](compose.yaml) expose PostgreSQL sur `127.0.0.1:5433`. Si nécessaire, faire correspondre les paramètres de connexion Spring Boot (URL, utilisateur et mot de passe) à la configuration PostgreSQL locale. Ne pas commiter d’identifiants personnels.

## Essayer l’API

Pour explorer la recherche d’offres, envoyer `GET /api/offres?page=0&size=10` à l’adresse indiquée au démarrage de Spring Boot. Selon la configuration de sécurité, utiliser un compte de test autorisé.

## Tests et qualité

```bash
./mvnw clean verify
```

Sous Windows : `.\mvnw.cmd clean verify`. Cette commande exécute les tests unitaires et d’intégration ; Testcontainers lance la base PostgreSQL de test et Flyway applique les migrations. Docker doit être démarré.

- [Guide des tests et de la couverture JaCoCo](TESTING.md)
- [Analyse de qualité avec SonarQube](SONARQUBE.md)
