package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache.Status;
import io.github.abhinavsingh6909.guardrail.provider.SimulatedLlmProvider;
import io.github.abhinavsingh6909.guardrail.provider.SimulationMode;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class ResponseCacheTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final UUID org = UUID.randomUUID();
    private final Optional<String> namespace = Optional.of("simulated-v1");

    @Test
    void disabledOrNonOptedInProviderMustBypassCache() {
        assertThat(new ResponseCache(redis, false, 300).keyFor(org, namespace, "Hello")).isEmpty();
        var cache = new ResponseCache(redis, true, 300);
        assertThat(cache.keyFor(org, Optional.empty(), "Hello")).isEmpty();
        assertThat(new SimulatedLlmProvider(SimulationMode.UNAVAILABLE, 0).cacheNamespace())
                .isEmpty();
        assertThat(new SimulatedLlmProvider(SimulationMode.RATE_LIMITED, 0).cacheNamespace())
                .isEmpty();
        verifyNoInteractions(redis);
    }

    @Test
    void keysMustIncludeExactPromptProviderVersionAndTenant() {
        var cache = new ResponseCache(redis, true, 300);
        String key = cache.keyFor(org, namespace, "secret Hello").orElseThrow();
        assertThat(key)
                .startsWith("guardrail:cache:v1:" + org + ":simulated-v1:")
                .doesNotContain("secret Hello");
        assertThat(cache.keyFor(org, namespace, "secret Hello")).contains(key);
        assertThat(cache.keyFor(org, namespace, "secret hello").orElseThrow()).isNotEqualTo(key);
        assertThat(cache.keyFor(org, namespace, "secret Hello ").orElseThrow()).isNotEqualTo(key);
        assertThat(cache.keyFor(UUID.randomUUID(), namespace, "secret Hello").orElseThrow())
                .isNotEqualTo(key);
        assertThat(cache.keyFor(org, Optional.of("simulated-v2"), "secret Hello").orElseThrow())
                .isNotEqualTo(key);
        assertThat(cache.keyFor(org, namespace, String.valueOf((char) 0xD800))).isEmpty();
        verifyNoInteractions(redis);
    }

    @Test
    @SuppressWarnings("unchecked")
    void cacheWriteUsesTtlAndLookupDoesNotRefreshIt() {
        var cache = new ResponseCache(redis, true, 120);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("key")).thenReturn("hello");
        cache.store("key", "hello", 5);
        verify(values).set("key", "hello", Duration.ofSeconds(120));
        assertThat(cache.lookup("key", 5).status()).isEqualTo(Status.HIT);
        verify(values).get("key");
        verifyNoMoreInteractions(values);
        cache.store("key", "too long", 5);
        verifyNoMoreInteractions(values);
    }

    @Test
    void ttlOutsideConfiguredBoundsMustBeRejected() {
        assertThatThrownBy(() -> new ResponseCache(redis, true, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ResponseCache(redis, true, 3601))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
