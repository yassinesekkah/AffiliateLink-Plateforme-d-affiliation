package com.affiliatelink.affiliate.metrics;

import com.affiliatelink.affiliate.logging.PostbackLog.RefusalReason;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class PostbackMetricsTest {
    @Test
    void refusedPostbackClosesItsChildObservationAndKeepsItsBusinessTimer() {
        var observations = ObservationRegistry.create();
        var completed = new AtomicReference<Observation.Context>();
        observations.observationConfig().observationHandler(new ObservationHandler<Observation.Context>() {
            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }

            @Override
            public void onStop(Observation.Context context) {
                completed.set(context);
            }
        });

        var meters = new SimpleMeterRegistry();
        try {
            var metrics = new PostbackMetrics(meters, observations);
            var parent = Observation.start("http.server.requests", observations);
            try (var ignored = parent.openScope()) {
                try (var attempt = metrics.start()) {
                    assertThat(observations.getCurrentObservation()).isNotSameAs(parent);
                    assertThat(observations.getCurrentObservation().getContext().getParentObservation())
                            .isSameAs(parent);
                    attempt.refused(RefusalReason.CLIC_INCONNU);
                }
                assertThat(observations.getCurrentObservation()).isSameAs(parent);
                assertThat(completed.get().getName()).isEqualTo("affiliate.postback.process");
                assertThat(completed.get().getLowCardinalityKeyValue("resultat").getValue()).isEqualTo("refuse");
                assertThat(completed.get().getLowCardinalityKeyValue("raison").getValue()).isEqualTo("CLIC_INCONNU");
                assertThat(meters.get("affiliate.postbacks").tags("resultat", "refuse", "raison", "CLIC_INCONNU")
                        .timer().count()).isEqualTo(1);
            } finally {
                parent.stop();
            }
        } finally {
            meters.close();
        }
    }
}
