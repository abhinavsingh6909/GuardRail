
package io.github.abhinavsingh6909.guardrail.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class ApiKeyGenerator {

    private static final SecureRandom RANDOM =
        new SecureRandom();

    private static final Pattern KEY_PATTERN =
        Pattern.compile("gr_[A-Za-z0-9_-]{43}");

    public String generate() {

        byte[] randomBytes = new byte[32];

        RANDOM.nextBytes(randomBytes);

        return "gr_" + Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(randomBytes);
    }

    public boolean isValidFormat(String apiKey) {

        return apiKey != null
            && KEY_PATTERN.matcher(apiKey).matches();
    }

    public String hash(String apiKey) {

        try {

            MessageDigest digest =
                MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                apiKey.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException e) {

            throw new IllegalStateException(
                "SHA-256 unavailable", e
            );
        }
    }
}
