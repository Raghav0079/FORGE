package com.forge.backend.storage;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class DatabaseTransactionTelemetry {

    private final Counter transactions;
    private final Counter failures;
    private final Timer duration;

    public DatabaseTransactionTelemetry(MeterRegistry meterRegistry) {
        this.transactions = Counter.builder("forge.database.transactions")
                .description("Database-backed service transactions")
                .register(meterRegistry);
        this.failures = Counter.builder("forge.database.transaction.failures")
                .description("Failed database-backed service transactions")
                .register(meterRegistry);
        this.duration = Timer.builder("forge.database.transaction.duration")
                .description("Database-backed service transaction duration")
                .register(meterRegistry);
    }

    public Timer.Sample start() {
        transactions.increment();
        return Timer.start();
    }

    public void complete(Timer.Sample sample) {
        sample.stop(duration);
    }

    public void fail(Timer.Sample sample) {
        failures.increment();
        sample.stop(duration);
    }

    public TransactionStats stats() {
        return new TransactionStats(
                transactions.count(),
                failures.count(),
                duration.mean(TimeUnit.MILLISECONDS),
                duration.max(TimeUnit.MILLISECONDS));
    }

    public record TransactionStats(
            double count,
            double failures,
            double averageDurationMs,
            double maxDurationMs
    ) {}
}
