package com.affiliatelink.affiliate.metrics;

import com.affiliatelink.affiliate.logging.PostbackLog;
import com.affiliatelink.affiliate.logging.PostbackLog.RefusalReason;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

@Component
public class PostbackMetrics {
    private final MeterRegistry registry;

    public PostbackMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public Attempt start() {
        return new Attempt(registry);
    }

    public void limited() {
        registry.counter("affiliate.postbacks.limites").increment();
    }

    public static final class Attempt implements AutoCloseable {
        private final MeterRegistry registry;
        private final Timer.Sample sample;
        private String result = "refuse";
        private String reason = "AUCUNE";

        private Attempt(MeterRegistry registry) {
            this.registry = registry;
            this.sample = Timer.start(registry);
        }

        public void processed(boolean created) {
            result = created ? "accepte" : "doublon";
            PostbackLog.processed(created);
        }

        public void refused(RefusalReason refusal) {
            reason = switch (refusal) {
                case CLIC_INCONNU, AUTRE_MARQUE, FENETRE_DEPASSEE, TYPE_INCOMPATIBLE, BUDGET_EPUISE -> refusal.name();
                default -> "AUCUNE";
            };
            PostbackLog.refused(refusal);
        }

        @Override
        public void close() {
            sample.stop(registry.timer("affiliate.postbacks", "resultat", result, "raison", reason));
        }
    }
}
