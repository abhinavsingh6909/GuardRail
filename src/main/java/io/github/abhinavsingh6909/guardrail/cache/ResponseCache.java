package io.github.abhinavsingh6909.guardrail.cache;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class ResponseCache {
    private static final Logger logger = LoggerFactory.getLogger(ResponseCache.class);
    private static final String PREFIX = "guardrail:cache:v1:";
    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final Duration ttl;

    public ResponseCache(
            StringRedisTemplate redis,
            @Value("${guardrail.cache.enabled:false}") boolean enabled,
            @Value("${guardrail.cache.ttl-seconds:300}") int ttlSeconds) {
        this.redis = Objects.requireNonNull(redis);
        if (ttlSeconds < 1 || ttlSeconds > 3600) {
            throw new IllegalArgumentException("Cache TTL must be between 1 and 3600 seconds");
        }
        this.enabled = enabled;
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public Optional<String> keyFor(UUID organizationId, Optional<String> namespace, String prompt) {
        Objects.requireNonNull(organizationId);
        Objects.requireNonNull(prompt);
        if (!enabled
                || namespace.isEmpty()
                || !namespace.get().matches("[A-Za-z0-9._-]{1,80}")
                || !StandardCharsets.UTF_8.newEncoder().canEncode(prompt)) {
            return Optional.empty();
        }
        // Do not normalize case, whitespace or Unicode. Invalid UTF-16 bypasses caching
        // so the UTF-8 encoder's replacement behavior cannot create false matches.
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(prompt.getBytes(StandardCharsets.UTF_8));
            return Optional.of(
                    PREFIX
                            + organizationId
                            + ":"
                            + namespace.get()
                            + ":"
                            + HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    public Lookup lookup(String key, int maxOutputBytes) {
        try {
            String value = redis.opsForValue().get(key);
            if (!valid(value, maxOutputBytes)) {
                return new Lookup(Status.MISS, null);
            }
            // Reads do not renew TTL.
            return new Lookup(Status.HIT, value);
        } catch (DataAccessException failure) {
            logger.warn("Response cache lookup unavailable");
            return new Lookup(Status.BYPASS, null);
        }
    }

    public void store(String key, String response, int maxOutputBytes) {
        if (!valid(response, maxOutputBytes)) {
            return;
        }
        try {
            // SET with TTL is one Redis operation. Never write a non-expiring entry.
            redis.opsForValue().set(key, response, ttl);
        } catch (DataAccessException failure) {
            // Financial settlement already committed. Cache failure is best effort.
            logger.warn("Response cache write unavailable");
        }
    }

    private boolean valid(String value, int maxOutputBytes) {
        return value != null
                && StandardCharsets.UTF_8.newEncoder().canEncode(value)
                && value.getBytes(StandardCharsets.UTF_8).length <= maxOutputBytes;
    }

    public enum Status {
        HIT,
        MISS,
        BYPASS
    }

    public record Lookup(Status status, String response) {}
}
