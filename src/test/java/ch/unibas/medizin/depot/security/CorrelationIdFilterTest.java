package ch.unibas.medizin.depot.security;

import ch.unibas.medizin.depot.config.GlobalExceptionHandler;
import ch.unibas.medizin.depot.config.RateLimitProperties;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CorrelationIdFilterTest {

    @Test
    void id_is_in_mdc_during_request_and_removed_afterwards() throws Exception {
        var filter = new CorrelationIdFilter();
        var request = new MockHttpServletRequest("GET", "/info");
        request.addHeader(CorrelationIdFilter.HEADER, "abc-123");
        var response = new MockHttpServletResponse();
        var seen = new AtomicReference<String>();

        filter.doFilter(request, response, (req, res) -> seen.set(MDC.get(CorrelationIdFilter.MDC_KEY)));

        assertEquals("abc-123", seen.get());
        assertEquals("abc-123", response.getHeader(CorrelationIdFilter.HEADER));
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void id_is_removed_from_mdc_when_chain_throws() {
        var filter = new CorrelationIdFilter();
        var request = new MockHttpServletRequest("GET", "/info");

        assertThrows(IllegalStateException.class, () -> filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            throw new IllegalStateException("boom");
        }));
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void rate_limit_response_carries_id() throws Exception {
        var correlationFilter = new CorrelationIdFilter();
        var rateLimitingFilter = new RateLimitingFilter(new RateLimitProperties(true, 1, Duration.ofMinutes(15)));
        rateLimitingFilter.doFilter(new MockHttpServletRequest("POST", "/admin/register"), new MockHttpServletResponse(), (req, res) -> { });
        var request = new MockHttpServletRequest("POST", "/admin/register");
        request.addHeader(CorrelationIdFilter.HEADER, "rate-limited-1");
        var response = new MockHttpServletResponse();

        correlationFilter.doFilter(request, response, (req, res) -> rateLimitingFilter.doFilter(req, res, (r, s) -> fail("must be rate limited")));

        assertEquals(429, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"correlationId\":\"rate-limited-1\""), response.getContentAsString());
    }

    @Test
    void unexpected_exception_becomes_generic_500() {
        var handler = new GlobalExceptionHandler();
        var webRequest = new ServletWebRequest(new MockHttpServletRequest("GET", "/list"), new MockHttpServletResponse());

        var response = handler.handleUnexpected(new IllegalStateException("internal secret"), webRequest);

        assertNotNull(response);
        assertEquals(500, response.getStatusCode().value());
        var body = assertInstanceOf(ProblemDetail.class, response.getBody());
        assertEquals("An unexpected error occurred", body.getDetail());
    }

}
