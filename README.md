# AffiliateLink

API REST d’affiliation pour annonceurs et éditeurs. L’application utilise Java 17, Spring Boot, Spring Security, Spring Modulith, PostgreSQL et Flyway. Le parcours couvre l’inscription, la connexion, le renouvellement, la déconnexion, les rôles et la propriété des offres et campagnes.

## Lancer en local

Prérequis — JDK 17, Docker avec Compose et un terminal PowerShell à la racine du dépôt. Les commandes utilisent le wrapper Maven du projet.

```powershell
docker compose up -d postgres
docker compose exec postgres pg_isready -U affiliatelink -d affiliatelink

$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($key) } finally { $rng.Dispose() }
$env:AFFILIATELINK_JWT_SECRET = [Convert]::ToBase64String($key)

.\mvnw.cmd spring-boot:run
```

Spring Boot détecte PostgreSQL dans `compose.yaml`. PostgreSQL écoute sur `127.0.0.1:5433` et l’API sur `http://localhost:8080`. Flyway initialise le schéma au démarrage. Pour conserver les access tokens entre deux redémarrages locaux, réutiliser la même clé. L’application lit aussi un fichier `.env` local ignoré par Git. En déploiement, injecter la clé depuis le gestionnaire de secrets de l’environnement.

Pour vérifier le projet, lancer `./mvnw.cmd verify` avec Docker démarré et `AFFILIATELINK_JWT_SECRET` disponible dans le terminal. Testcontainers démarre son propre PostgreSQL. La suite couvre notamment la rotation concurrente, le logout, les rôles et la propriété avec des JWT signés.

## Parcours API

Dans Postman, définir `baseUrl` à `http://localhost:8080`. Les exemples utilisent des comptes fictifs et les variables Postman `adminAccess`, `accessToken`, `refreshToken`, `advertiserId`, `offerId` et `campaignId`. Enregistrer les identifiants et tokens depuis les réponses correspondantes.

### Inscrire et activer un compte

Envoyer les inscriptions en mode **No Auth**. Les deux routes renvoient `201 Created` avec un profil `PENDING`.

```http
POST {{baseUrl}}/api/advertisers
Content-Type: application/json

{"email":"advertiser@example.test","password":"Demo-Advertiser-42!","companyName":"Demo Studio"}
```

```http
POST {{baseUrl}}/api/publishers
Content-Type: application/json

{"email":"publisher@example.test","password":"Demo-Publisher-42!","firstName":"Camille","lastName":"Demo","niche":"GAMING"}
```

Pour initialiser le premier administrateur **sur la base locale de démonstration**, inscrire un compte distinct `admin@example.test` via `POST /api/publishers` avec son propre mot de passe. Ensuite, ouvrir `psql` avec `docker compose exec postgres psql -U affiliatelink -d affiliatelink` et exécuter ces commandes pour ce seul profil de démonstration.

```sql
BEGIN;
UPDATE security_credentials
SET role = 'ADMIN'
WHERE profile_id = (SELECT id FROM profile_profiles WHERE email = 'admin@example.test');
UPDATE profile_profiles SET status = 'ACTIVE' WHERE email = 'admin@example.test';
COMMIT;
```

Se connecter avec ce compte via `/api/auth/login` et enregistrer son `accessToken` dans `adminAccess`. Enregistrer l’`id` de l’annonceur inscrit dans `advertiserId`, puis l’activer. Réponse attendue `204 No Content`.

```http
PATCH {{baseUrl}}/api/admin/profiles/{{advertiserId}}/status
Authorization: Bearer {{adminAccess}}
Content-Type: application/json

{"status":"ACTIVE"}
```

### Se connecter et écrire une offre ou une campagne

Le login renvoie `200 OK` avec `accessToken` et `refreshToken`. À chaque requête protégée, envoyer l’access token dans l’en-tête `Authorization`.

```http
POST {{baseUrl}}/api/auth/login
Content-Type: application/json

{"email":"advertiser@example.test","password":"Demo-Advertiser-42!"}
```

```http
POST {{baseUrl}}/api/offres
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{"advertiserId":{{advertiserId}},"title":"Offre démo","description":"Affiliation gaming","landingUrl":"https://example.test/offre","niche":"GAMING","tags":["gaming"]}
```

La création renvoie `201 Created`. Le propriétaire est le `sub` du JWT. Le champ `advertiserId` du JSON fait partie du contrat de requête existant. Pour modifier l’offre, envoyer le même type de corps à `PUT /api/offres/{id}` avec le JWT du propriétaire. La modification renvoie `200 OK`.

```http
POST {{baseUrl}}/api/offres/{{offerId}}/campaigns
Authorization: Bearer {{accessToken}}
Content-Type: application/json

{"name":"Campagne démo","startDate":"2030-01-01","endDate":"2030-02-01","budget":1000,"payoutModel":"CPC","payoutValue":2}
```

La campagne est créée en `DRAFT` avec `201 Created`. Pour l’activer, utiliser `PATCH /api/campaigns/{{campaignId}}/status` avec le même en-tête Bearer et le corps `{"status":"ACTIVE"}`. La réponse attendue est `204 No Content`.

### Renouveler et fermer la session

Envoyer ces requêtes en **No Auth**, avec le refresh token dans le corps. Après un refresh réussi, remplacer les deux tokens dans Postman par ceux de la réponse `200 OK`.

```http
POST {{baseUrl}}/api/auth/refresh
Content-Type: application/json

{"refreshToken":"{{refreshToken}}"}
```

```http
POST {{baseUrl}}/api/auth/logout
Content-Type: application/json

{"refreshToken":"{{refreshToken}}"}
```

Le logout renvoie `204 No Content`. Réutiliser le refresh token de cette session sur `/api/auth/refresh` renvoie ensuite `401`.

## Choix de sécurité

| Choix | Application dans AffiliateLink |
|---|---|
| Mot de passe | `PasswordEncoderFactories` fournit un encodeur délégué avec BCrypt pour les nouveaux mots de passe. Le login passe par `AuthenticationManager` et `DaoAuthenticationProvider`. |
| Access token | JWT `HS256` signé avec Nimbus, valable 10 minutes. La clé secrète est partagée entre l’encodeur et le décodeur du même backend. `sub` identifie le profil et `roles` contient ses autorités `ROLE_*`. Le décodeur vérifie la signature, les dates et l’issuer `affiliatelink`, puis un validateur vérifie le statut du compte en base. |
| Refresh token | Token opaque aléatoire. PostgreSQL conserve son empreinte SHA-256 et son expiration. Le renouvellement remplace l’empreinte sous verrou dans une transaction et fixe une nouvelle échéance à 7 jours. |
| Logout | Supprime la session de renouvellement correspondante. L’access token déjà émis reste utilisable jusqu’à expiration tant que le compte reste actif. |
| Autorisation | `ADMIN` gère le statut des profils. `ADVERTISER` écrit dans les offres et campagnes sous contrôle de propriété. Les consultations demandent un JWT valide et sont accessibles aux trois rôles. |
| Transport et erreurs | L’API utilise un Bearer explicite et une chaîne stateless. Les sessions HTTP, la connexion par formulaire, HTTP Basic et CSRF sont désactivés dans cette configuration. Les refus de sécurité utilisent `application/problem+json`. |

Références sur la signature, le renouvellement et le format des erreurs. [RFC 7518](https://www.rfc-editor.org/rfc/rfc7518.html#section-3.2), [RFC 9700](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14), [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457.html)

## Chaîne Spring Security

Le schéma suit les filtres et composants qui décident de l’accès dans cette application. `ExceptionTranslationFilter` enveloppe l’autorisation et peut aussi traiter un refus de propriété levé plus loin dans le service.

```mermaid
flowchart TD
    client["Requête HTTP"] --> proxy["DelegatingFilterProxy → FilterChainProxy"]
    proxy --> context["SecurityContextHolderFilter"]
    context --> bearer{"BearerTokenAuthenticationFilter · Bearer fourni ?"}
    bearer -->|"Oui"| decoder["JwtAuthenticationProvider → JwtDecoder"]
    decoder -->|"JWT refusé"| entry["AuthenticationEntryPoint · 401"]
    decoder -->|"JWT valide et compte actif"| converter["JwtAuthenticationConverter → autorités ROLE_*"]
    bearer -->|"Non"| anonymous["AnonymousAuthenticationFilter"]
    converter --> anonymous
    anonymous --> translation["ExceptionTranslationFilter"]
    translation --> authz{"AuthorizationFilter · route et rôle"}
    authz -->|"Authentification requise"| entry
    authz -->|"Rôle insuffisant"| denied["AccessDeniedHandler · 403"]
    authz -->|"Autorisé"| mvc["DispatcherServlet → contrôleur → service"]
    mvc -->|"Propriétaire incorrect sur une écriture"| denied
    mvc -->|"Opération autorisée"| result["Réponse de l’API"]
```

Le login, le refresh et le logout peuvent atteindre le contrôleur sans Bearer. Le contrôleur de login déclenche la vérification du mot de passe. Les contrôleurs de refresh et de logout transmettent le refresh token du corps à `RefreshTokenService`. Un `401` signifie que l’authentification manque ou est refusée. Un `403` signifie que l’identité est reconnue et que le rôle ou la propriété bloque l’opération. [Architecture des filtres Spring Security](https://docs.spring.io/spring-security/reference/servlet/architecture.html), [Validation JWT et conversion des autorités](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html)
