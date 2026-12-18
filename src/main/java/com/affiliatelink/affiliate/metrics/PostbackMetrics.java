package com.affiliatelink.affiliate.metrics;

import com.affiliatelink.affiliate.logging.PostbackLog;
import com.affiliatelink.affiliate.logging.PostbackLog.RefusalReason;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.stereotype.Component;

@Component
public class PostbackMetrics {
    private final MeterRegistry registry;
    private final ObservationRegistry observations;

    public PostbackMetrics(MeterRegistry registry, ObservationRegistry observations) {
        this.registry = registry;
        this.observations = observations;
    }

    public Attempt start() {
        return new Attempt(registry, Observation.start("affiliate.postback.process", observations));
    }

    public void limited() {
        registry.counter("affiliate.postbacks.limites").increment();
    }

    public static final class Attempt implements AutoCloseable {
        private final MeterRegistry registry;
        private final Timer.Sample sample;
        private final Observation observation;
        private final Observation.Scope scope;
        private String result = "refuse";
        private String reason = "AUCUNE";

        private Attempt(MeterRegistry registry, Observation observation) {
            this.registry = registry;
            this.sample = Timer.start(registry);
            this.observation = observation;
            this.scope = observation.openScope();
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
            try (scope) {
                sample.stop(registry.timer("affiliate.postbacks", "resultat", result, "raison", reason));
                observation.lowCardinalityKeyValue("resultat", result)
                        .lowCardinalityKeyValue("raison", reason);
            } finally {
                observation.stop();
            }
        }
    }
}
