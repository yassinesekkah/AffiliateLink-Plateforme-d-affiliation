package com.affiliatelink.common;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class CommittedCounters {
    private final MeterRegistry registry;

    public CommittedCounters(MeterRegistry registry) {
        this.registry = registry;
    }

    public void increment(String name, String tag, String value) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                registry.counter(name, tag, value).increment();
            }
        });
    }
}
