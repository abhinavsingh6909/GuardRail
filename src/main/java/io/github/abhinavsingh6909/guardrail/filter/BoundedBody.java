package io.github.abhinavsingh6909.guardrail.filter;

import java.io.IOException;
import java.io.InputStream;

/** Read at most limit + 1 bytes, independently of a client-declared length. */
public final class BoundedBody {
    public static final int MAX_BYTES = 32 * 1024;

    private BoundedBody() {}

    public static byte[] read(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new TooLargeException();
        }
        return bytes;
    }

    public static final class TooLargeException extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
