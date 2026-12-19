package io.github.abhinavsingh6909.guardrail.ratelimit;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {
    private static final long WINDOW_MS = 60_000;
    private static final int MAX_LIMIT = 1_000_000_000;
    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> script;
    private final int rpm;
    private final int tpm;
    private final int authRpm;

    public RateLimitService(
            StringRedisTemplate redis,
            @Value("${guardrail.ratelimit.requests-per-minute:120}") int rpm,
            @Value("${guardrail.ratelimit.tokens-per-minute:120000}") int tpm,
            @Value("${guardrail.ratelimit.auth-requests-per-minute:600}") int authRpm) {
        this.redis = Objects.requireNonNull(redis);
        this.rpm = validateLimit(rpm);
        this.tpm = validateLimit(tpm);
        this.authRpm = validateLimit(authRpm);
        this.script = new DefaultRedisScript<>();
        this.script.setLocation(new ClassPathResource("redis/rate-limit.lua"));
        this.script.setResultType(Long.class);
    }

    private int validateLimit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("Rate limits must be between 1 and 1000000000");
        }
        return limit;
    }

    public void checkChat(UUID organizationId, int estimatedMaximumTokens) {
        acquire(
                "guardrail:rl:chat:" + Objects.requireNonNull(organizationId),
                rpm,
                tpm,
                estimatedMaximumTokens,
                WINDOW_MS);
    }

    public void checkAuthentication(String remoteAddress) {
        acquire(
                "guardrail:rl:auth:" + Objects.requireNonNull(remoteAddress),
                authRpm,
                0,
                0,
                WINDOW_MS);
    }

    // Also used by integration tests with short windows. No client controls these arguments.
    void acquire(String key, int requestLimit, int tokenLimit, int tokenCost, long windowMs) {
        if (requestLimit < 1
                || requestLimit > MAX_LIMIT
                || tokenLimit < 0
                || tokenLimit > MAX_LIMIT
                || tokenCost < 0
                || windowMs < 1
                || windowMs > WINDOW_MS) {
            throw new IllegalArgumentException("Invalid quota parameters");
        }
        if (tokenCost > tokenLimit) {
            throw new ExceededException(0, true);
        }
        Long result;
        try {
            result =
                    redis.execute(
                            script,
                            List.of(key),
                            Integer.toString(requestLimit),
                            Integer.toString(tokenLimit),
                            Integer.toString(tokenCost),
                            Long.toString(windowMs));
        } catch (DataAccessException failure) {
            // A timeout may have consumed quota; never retry automatically or fail open.
            throw new UnavailableException();
        }
        if (result == null || result < -1 || result > windowMs) {
            throw new UnavailableException();
        }
        if (result == -1) {
            throw new ExceededException(0, true);
        }
        if (result > 0) {
            throw new ExceededException((result + 999) / 1000, false);
        }
    }

    public static class ExceededException extends RuntimeException {
        private final long retryAfterSeconds;
        private final boolean requestTooLarge;

        public ExceededException(long retryAfterSeconds, boolean requestTooLarge) {
            this.retryAfterSeconds = retryAfterSeconds;
            this.requestTooLarge = requestTooLarge;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }

        public boolean requestTooLarge() {
            return requestTooLarge;
        }
    }

    public static class UnavailableException extends RuntimeException {}
}
