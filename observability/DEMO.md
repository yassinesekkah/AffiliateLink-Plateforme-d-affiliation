# Démo AffiliateLink dans Grafana

## Démarrage

1. Démarrer Docker Desktop et lancer `docker compose -f compose.observability.yaml up -d --wait`.
2. Lancer AffiliateLink avec le profil `dev` depuis la racine du projet. Le profil exporte les métriques toutes les 10 secondes et envoie les traces et les logs de postback à la même stack.
3. Ouvrir [AffiliateLink — Activité métier](http://localhost:3000/d/affiliatelink-activite). Choisir **Last 30 minutes** si nécessaire. Les compteurs affichent les cumuls depuis le démarrage de l’application.
4. Préparer un administrateur, un annonceur actif et un publisher actif. Prévoir une campagne CPC avec un lien actif, une campagne CPA avec du budget et une autre campagne active dont l’annonceur pourra être suspendu.

Les collections [Participation](../postman/collections/US1-participation.postman_collection.json), [Jeton postback](../postman/collections/US3-postback-token.postman_collection.json) et [Conversions](../postman/collections/US3-conversions.postman_collection.json) donnent les requêtes de départ.

## Scénarios et résultats attendus

| Action | Résultat à observer |
|---|---|
| Ouvrir deux fois un lien d’affiliation CPC neuf depuis la même IP, en moins de dix minutes. | Deux redirections HTTP 302. **Clics** augmente de 1 pour chaque valeur de `facturable`. **Commissions créées** augmente de 1 pour CPC si le budget couvre le clic. |
| Ouvrir un lien CPA sans suivre la redirection et relever `aff_click_id` dans `Location`. Envoyer un postback `SALE` valide avec ce clic, le jeton technique de son annonceur et un nouvel `orderId`. Réenvoyer la même requête. | HTTP 201 puis 200. **Postbacks** augmente de 1 pour `accepte` et de 1 pour `doublon`. **Commissions créées** augmente une seule fois pour CPA. |
| Envoyer `SALE` avec un UUID de clic inexistant et un `orderId` inédit. | HTTP 404. **Refus par motif** augmente de 1 pour `CLIC_INCONNU`. **Latence moyenne** affiche une durée après les premières requêtes traitées. |
| Attendre une minute sans postback pour l’annonceur. Envoyer ensuite six postbacks authentifiés en moins d’une minute avec le quota par défaut de cinq requêtes. | Le sixième renvoie HTTP 429 avec `Retry-After`. **Postbacks limités** augmente de 1. |
| Valider une commission en attente et en refuser une autre avec un motif, via `PATCH /api/commissions/{id}/status` et le jeton de leur annonceur. | HTTP 204 pour les deux opérations. **Décisions sur les commissions** augmente de 1 pour `validee` et de 1 pour `refusee`. |
| Consommer le budget d’une campagne, puis suspendre un autre annonceur avec une campagne active via `PATCH /api/admin/profiles/{id}/status`. | Après les événements asynchrones, **Pauses automatiques** augmente pour `budget_epuise` et `advertiser_suspendu`. |

Attendre au moins un intervalle d’export après chaque scénario. Une série métier apparaît après son premier événement.

## Du refus aux logs

1. Relever le `traceId` du refus `CLIC_INCONNU` dans `logs/affiliatelink.log`.
2. Dans **Explore → Tempo**, chercher ce `traceId` et ouvrir le span `affiliate.postback.process`.
3. Choisir **Logs for this span**. Dans Loki, vérifier le même identifiant de trace, `resultat=refuse` et `raison=CLIC_INCONNU`.

## Vérification du projet

Lancer `mvn clean verify` avec Docker Desktop actif. Les scénarios de `FullIntegrationIT` vérifient les six métriques métier sur PostgreSQL Testcontainers.
