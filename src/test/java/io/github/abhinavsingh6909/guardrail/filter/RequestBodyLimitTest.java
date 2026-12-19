package io.github.abhinavsingh6909.guardrail.filter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.abhinavsingh6909.guardrail.security.SecurityErrorWriter;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestBodyLimitTest {
    @Test
    void exactLimitIsAcceptedAndBytesArePreserved() throws Exception {
        byte[] bytes = new byte[BoundedBody.MAX_BYTES];
        Arrays.fill(bytes, (byte) 'x');
        assertArrayEquals(bytes, BoundedBody.read(new ByteArrayInputStream(bytes)));
    }

    @Test
    void unknownLengthStreamIsReadAtMostLimitPlusOne() {
        var input = new ByteArrayInputStream(new byte[BoundedBody.MAX_BYTES + 100]);
        assertThrows(BoundedBody.TooLargeException.class, () -> BoundedBody.read(input));
        assertEquals(99, input.available());
    }

    @Test
    void filterRejectsOversizedUnknownLengthWithoutInvokingMvc() throws Exception {
        var writer = mock(SecurityErrorWriter.class);
        var filter = new RequestBodyLimitFilter(writer);
        var request =
                new MockHttpServletRequest("POST", "/api/v1/chat") {
                    @Override
                    public long getContentLengthLong() {
                        return -1;
                    }

                    @Override
                    public int getContentLength() {
                        return -1;
                    }
                };
        request.setContent(new byte[BoundedBody.MAX_BYTES + 1]);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> fail("Rejected body reached MVC"));
        verify(writer)
                .write(
                        response,
                        413,
                        "REQUEST_BODY_TOO_LARGE",
                        "Request body must not exceed 32768 bytes.");
        assertEquals("REQUEST_BODY_TOO_LARGE", request.getAttribute(ChatMetricsFilter.ERROR_CODE));
    }

    @Test
    void filterPassesSmallBodyWithUnknownLengthWithoutChangingContent() throws Exception {
        var filter = new RequestBodyLimitFilter(mock(SecurityErrorWriter.class));
        var request =
                new MockHttpServletRequest("POST", "/api/v1/chat") {
                    @Override
                    public long getContentLengthLong() {
                        return -1;
                    }
                };
        byte[] bytes = "{\"prompt\":\"Hello\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        request.setContent(bytes);
        filter.doFilter(
                request,
                new MockHttpServletResponse(),
                (req, res) -> assertArrayEquals(bytes, req.getInputStream().readAllBytes()));
    }
}
