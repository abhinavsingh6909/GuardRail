package io.github.abhinavsingh6909.guardrail.observability;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ChatMetricsTest {
    private static final ChatMetrics.Observation HIT =
            new ChatMetrics.Observation(ChatMetrics.Cache.HIT, ChatMetrics.Route.CACHE, 0);
    private static final ChatMetrics.Observation DIRECT =
            new ChatMetrics.Observation(ChatMetrics.Cache.BYPASS, ChatMetrics.Route.PRIMARY, 1);

    @Test
    void emptySnapshotHasFixedVocabulary() {
        var snapshot = new ChatMetrics().snapshot();
        assertEquals(0L, snapshot.started());
        assertEquals(0L, snapshot.completed());
        assertEquals(0L, snapshot.inFlight());
        assertEquals(ChatMetrics.Status.values().length, snapshot.statusCounts().size());
        assertEquals(10, snapshot.latencyBuckets().size());
        assertEquals(0L, sum(snapshot.statusCounts().values()));
    }

    @Test
    void activePeakAndSnapshotAreCoherent() {
        var metrics = new ChatMetrics();
        metrics.begin();
        metrics.begin();
        var during = metrics.snapshot();
        assertEquals(2L, during.inFlight());
        metrics.finish(200, 10_000_000, false, DIRECT, null);
        metrics.finish(200, 5_000_000, true, HIT, null);
        var after = metrics.snapshot();
        assertEquals(2L, after.started());
        assertEquals(2L, after.completed());
        assertEquals(0L, after.inFlight());
        assertEquals(2L, after.peakInFlight());
        assertEquals(1L, after.virtualThreadRequests());
        assertEquals(1L, after.platformThreadRequests());
        assertEquals(1L, after.successfulProviderAttempts());
        assertEquals(1L, after.successfulCacheCounts().get(ChatMetrics.Cache.HIT).longValue());
        assertEquals(15_000_000L, after.totalLatencyNanos());
        assertEquals(10_000_000L, after.maxLatencyNanos());
        assertEquals(2L, during.inFlight());
        assertEquals(0L, during.completed());
    }

    @Test
    void errorClassificationIsBoundedAndDoesNotCountFailedResponseMetadata() {
        var metrics = new ChatMetrics();
        metrics.begin();
        metrics.finish(429, 1, false, DIRECT, "BUDGET_EXCEEDED");
        metrics.begin();
        metrics.finish(429, 2, false, null, "client-supplied-label");
        metrics.begin();
        metrics.finish(504, 3, false, null, "PROVIDER_TIMEOUT");
        var snapshot = metrics.snapshot();
        assertEquals(2L, snapshot.statusCounts().get(ChatMetrics.Status.HTTP_429).longValue());
        assertEquals(
                1L,
                snapshot.rejectionCounts().get(ChatMetrics.Rejection.BUDGET_EXCEEDED).longValue());
        assertEquals(
                1L, snapshot.rejectionCounts().get(ChatMetrics.Rejection.OTHER_429).longValue());
        assertEquals(
                1L,
                snapshot.rejectionCounts().get(ChatMetrics.Rejection.PROVIDER_TIMEOUT).longValue());
        assertEquals(0L, snapshot.successfulProviderAttempts());
        assertEquals(0L, sum(snapshot.successfulCacheCounts().values()));
    }

    @Test
    void histogramPlacesBoundaryAndOverflowExactlyOnce() {
        var metrics = new ChatMetrics();
        for (long nanos : new long[] {5_000_000, 5_000_001, 5_000_000_001L}) {
            metrics.begin();
            metrics.finish(200, nanos, false, HIT, null);
        }
        var snapshot = metrics.snapshot();
        assertEquals(1L, snapshot.latencyBuckets().get("0_5_MS").longValue());
        assertEquals(1L, snapshot.latencyBuckets().get("5_10_MS").longValue());
        assertEquals(1L, snapshot.latencyBuckets().get("OVER_5000_MS").longValue());
        assertEquals(3L, sum(snapshot.latencyBuckets().values()));
    }

    @Test
    void successfulFallbackCountsAttemptsWithoutTreatingHitsAsProviderCalls() {
        var metrics = new ChatMetrics();
        metrics.begin();
        metrics.finish(
                200,
                10,
                false,
                new ChatMetrics.Observation(
                        ChatMetrics.Cache.BYPASS, ChatMetrics.Route.FALLBACK, 2),
                null);
        metrics.begin();
        metrics.finish(
                200,
                15,
                false,
                new ChatMetrics.Observation(
                        ChatMetrics.Cache.BYPASS, ChatMetrics.Route.CIRCUIT_SKIP_FALLBACK, 1),
                null);
        var snapshot = metrics.snapshot();
        assertEquals(3L, snapshot.successfulProviderAttempts());
        assertEquals(
                1L, snapshot.successfulRouteCounts().get(ChatMetrics.Route.FALLBACK).longValue());
        assertEquals(
                1L,
                snapshot.successfulRouteCounts()
                        .get(ChatMetrics.Route.CIRCUIT_SKIP_FALLBACK)
                        .longValue());
    }

    @Test
    void concurrentUpdatesDoNotLoseRequests() throws Exception {
        var metrics = new ChatMetrics();
        var tasks = new ArrayList<Callable<Void>>();
        for (int i = 0; i < 1000; i++) {
            tasks.add(
                    () -> {
                        metrics.begin();
                        metrics.finish(200, 1000, true, HIT, null);
                        return null;
                    });
        }
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var future : executor.invokeAll(tasks)) {
                future.get();
            }
        }
        var snapshot = metrics.snapshot();
        assertEquals(1000L, snapshot.completed());
        assertEquals(1000L, snapshot.virtualThreadRequests());
        assertEquals(1000L, sum(snapshot.statusCounts().values()));
        assertEquals(1000L, sum(snapshot.latencyBuckets().values()));
        assertEquals(0L, snapshot.inFlight());
    }

    private long sum(Iterable<Long> values) {
        long total = 0;
        for (long value : values) {
            total += value;
        }
        return total;
    }
}
