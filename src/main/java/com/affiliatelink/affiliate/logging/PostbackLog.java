package com.affiliatelink.affiliate.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PostbackLog {

    private static final Logger log = LoggerFactory.getLogger(PostbackLog.class);

    private PostbackLog() {
    }

    public static void processed(boolean created) {
        log.atInfo()
                .addKeyValue("event", "postback")
                .addKeyValue("resultat", created ? "accepte" : "doublon")
                .log("Postback traité");
    }

    public static void refused(RefusalReason reason) {
        log.atInfo()
                .addKeyValue("event", "postback")
                .addKeyValue("resultat", "refuse")
                .addKeyValue("raison", reason.name())
                .log("Postback refusé");
    }

    public static void limited(long retryAfterSeconds) {
        log.atInfo()
                .addKeyValue("event", "postback")
                .addKeyValue("resultat", "limite")
                .addKeyValue("retry_after_seconds", retryAfterSeconds)
                .log("Quota de postbacks dépassé");
    }

    public enum RefusalReason {
        CLIC_INCONNU,
        PARTICIPATION_INTROUVABLE,
        CAMPAGNE_INTROUVABLE,
        AUTRE_MARQUE,
        FENETRE_DEPASSEE,
        TYPE_INCOMPATIBLE,
        COMMANDE_INCOMPATIBLE,
        CAMPAGNE_INACTIVE,
        MONTANT_VENTE_REQUIS,
        MONTANT_COMMISSION_INVALIDE,
        BUDGET_EPUISE
    }
}
