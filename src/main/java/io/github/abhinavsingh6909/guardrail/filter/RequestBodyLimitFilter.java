package io.github.abhinavsingh6909.guardrail.filter;

import io.github.abhinavsingh6909.guardrail.security.SecurityErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.springframework.web.filter.OncePerRequestFilter;

/** Installed after authorization, not as an independently registered servlet filter. */
public class RequestBodyLimitFilter extends OncePerRequestFilter {
    private final SecurityErrorWriter errors;

    public RequestBodyLimitFilter(SecurityErrorWriter errors) {
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // The only body-consuming application endpoints use synchronous POST.
        return !"POST".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        // Do not accept compressed bodies: a compressed-size cap is not a
        // decompressed-size cap. Multiple Content-Encoding headers are rejected.
        var encodings = Collections.list(request.getHeaders("Content-Encoding"));
        if (encodings.size() > 1
                || (encodings.size() == 1
                        && !"identity".equalsIgnoreCase(encodings.getFirst().strip()))) {
            reject(
                    request,
                    response,
                    415,
                    "UNSUPPORTED_CONTENT_ENCODING",
                    "Only identity request content encoding is supported.");
            return;
        }

        if (request.getContentLengthLong() > BoundedBody.MAX_BYTES) {
            tooLarge(request, response);
            return;
        }

        byte[] body;
        try {
            // Covers unknown lengths and chunked transfer; no allocation based
            // on untrusted Content-Length or unbounded stream consumption.
            body = BoundedBody.read(request.getInputStream());
        } catch (BoundedBody.TooLargeException e) {
            tooLarge(request, response);
            return;
        }

        chain.doFilter(new BufferedRequest(request, body), response);
    }

    private void tooLarge(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        reject(
                request,
                response,
                413,
                "REQUEST_BODY_TOO_LARGE",
                "Request body must not exceed 32768 bytes.");
    }

    private void reject(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String code,
            String message)
            throws IOException {
        request.setAttribute(ChatMetricsFilter.ERROR_CODE, code);
        errors.write(response, status, code, message);
    }

    private static final class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] body;

        BufferedRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] bytes, int offset, int length) {
                    return input.read(bytes, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException(
                            "Asynchronous request streaming is unsupported");
                }
            };
        }

        @Override
        public BufferedReader getReader() throws IOException {
            String encoding = getCharacterEncoding();
            return encoding == null
                    ? new BufferedReader(
                            new InputStreamReader(getInputStream(), StandardCharsets.UTF_8))
                    : new BufferedReader(new InputStreamReader(getInputStream(), encoding));
        }
    }
}
