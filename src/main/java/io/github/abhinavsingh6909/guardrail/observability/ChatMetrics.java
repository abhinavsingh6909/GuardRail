package io.github.abhinavsingh6909.guardrail.observability;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Process-local, bounded-cardinality operational counters for synchronous chat requests. The
 * ledger, not this volatile registry, is the billing authority.
 */
public final class ChatMetrics {
    public enum Status {
        HTTP_200,
        HTTP_400,
        HTTP_401,
        HTTP_403,
        HTTP_413,
        HTTP_415,
        HTTP_429,
        HTTP_500,
        HTTP_503,
        HTTP_504,
        OTHER;

        public static Status from(int status) {
            return switch (status) {
                case 200 -> HTTP_200;
                case 400 -> HTTP_400;
                case 401 -> HTTP_401;
                case 403 -> HTTP_403;
                case 413 -> HTTP_413;
                case 415 -> HTTP_415;
                case 429 -> HTTP_429;
                case 500 -> HTTP_500;
                case 503 -> HTTP_503;
                case 504 -> HTTP_504;
                default -> OTHER;
            };
        }
    }

    public enum Cache {
        HIT,
        MISS,
        BYPASS
    }

    public enum Route {
        CACHE,
        PRIMARY,
        FALLBACK,
        CIRCUIT_SKIP_FALLBACK
    }

    public enum Rejection {
        BUDGET_EXCEEDED,
        RATE_LIMITED,
        TOKEN_LIMIT_EXCEEDED,
        RATE_LIMIT_UNAVAILABLE,
        PROVIDER_TIMEOUT,
        PROVIDER_UNAVAILABLE,
        PROVIDER_RATE_LIMITED,
        PROVIDER_INTERRUPTED,
        PROVIDER_CIRCUIT_OPEN,
        PROVIDER_CAPACITY_EXHAUSTED,
        REQUEST_BODY_TOO_LARGE,
        UNSUPPORTED_CONTENT_ENCODING,
        OTHER_429,
        OTHER;

        public static Rejection from(String code, int status) {
            if (code != null) {
                // Map only the finite vocabulary; never add a client-supplied label.
                for (Rejection reason : values()) {
                    if (reason.name().equals(code)) {
                        return reason;
                    }
                }
            }
            return status == 429 ? OTHER_429 : OTHER;
        }
    }

    public record Observation(Cache cache, Route route, int providerAttempts) {}

    public record Snapshot(
            long started,
            long completed,
            long inFlight,
            long peakInFlight,
            long virtualThreadRequests,
            long platformThreadRequests,
            Map<Status, Long> statusCounts,
            Map<Cache, Long> successfulCacheCounts,
            Map<Route, Long> successfulRouteCounts,
            Map<Rejection, Long> rejectionCounts,
            long successfulProviderAttempts,
            long totalLatencyNanos,
            long maxLatencyNanos,
            Map<String, Long> latencyBuckets) {}

    // Exclusive buckets with inclusive upper bounds. Last bucket is overflow.
    private static final long[] BOUNDS_MS = {5, 10, 25, 50, 100, 250, 500, 1000, 5000};
    private final long[] histogram = new long[BOUNDS_MS.length + 1];
    private final EnumMap<Status, Long> statuses = counters(Status.class);
    private final EnumMap<Cache, Long> caches = counters(Cache.class);
    private final EnumMap<Route, Long> routes = counters(Route.class);
    private final EnumMap<Rejection, Long> rejections = counters(Rejection.class);
    private long started, completed, active, peak, virtualRequests, platformRequests;
    private long providerAttempts, totalLatency, maxLatency;

    private static <E extends Enum<E>> EnumMap<E, Long> counters(Class<E> type) {
        var map = new EnumMap<E, Long>(type);
        for (E key : type.getEnumConstants()) {
            map.put(key, 0L);
        }
        return map;
    }

    private static <E extends Enum<E>> void increment(EnumMap<E, Long> map, E key) {
        map.put(key, map.get(key) + 1);
    }

    // Only short in-memory operations are synchronized; no network/DB/provider
    // work or log I/O is done under this lock. Snapshot invariants are coherent.
    public synchronized void begin() {
        started++;
        active++;
        peak = Math.max(peak, active);
    }

    public synchronized void finish(
            int status,
            long nanos,
            boolean virtualThread,
            Observation observation,
            String errorCode) {
        active--;
        completed++;
        if (virtualThread) {
            virtualRequests++;
        } else {
            platformRequests++;
        }
        increment(statuses, Status.from(status));
        if (status == 200 && observation != null) {
            increment(caches, observation.cache());
            increment(routes, observation.route());
            providerAttempts += observation.providerAttempts();
        } else if (status >= 400) {
            increment(rejections, Rejection.from(errorCode, status));
        }
        long duration = Math.max(0, nanos);
        totalLatency += duration;
        maxLatency = Math.max(maxLatency, duration);
        int bucket = 0;
        while (bucket < BOUNDS_MS.length && duration > BOUNDS_MS[bucket] * 1_000_000L) {
            bucket++;
        }
        histogram[bucket]++;
    }

    public synchronized Snapshot snapshot() {
        Map<String, Long> buckets = new LinkedHashMap<>();
        long lower = 0;
        for (int i = 0; i < BOUNDS_MS.length; i++) {
            long upper = BOUNDS_MS[i];
            buckets.put(lower + "_" + upper + "_MS", histogram[i]);
            lower = upper;
        }
        buckets.put("OVER_" + lower + "_MS", histogram[BOUNDS_MS.length]);
        return new Snapshot(
                started,
                completed,
                active,
                peak,
                virtualRequests,
                platformRequests,
                Map.copyOf(statuses),
                Map.copyOf(caches),
                Map.copyOf(routes),
                Map.copyOf(rejections),
                providerAttempts,
                totalLatency,
                maxLatency,
                Map.copyOf(buckets));
    }
}
