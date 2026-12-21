package ch.unibas.medizin.depot.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Tags every request with a correlation ID: taken from the {@value #HEADER} request header when it is
 * well-formed, otherwise generated. It is put into the MDC (so it appears in every log line written
 * while handling the request, including the tenant audit log) and echoed in the response header.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@NullMarked
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Correlation-ID";

    public static final String MDC_KEY = "correlationId";

    // Client-supplied IDs end up verbatim in log files and response headers, so only a short,
    // plain token is accepted (a UUID fits); anything else is replaced rather than sanitized.
    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected void doFilterInternal(final HttpServletRequest request, final HttpServletResponse response, final FilterChain chain)
            throws ServletException, IOException {
        final var correlationId = resolve(request.getHeader(HEADER));

        MDC.put(MDC_KEY, correlationId);
        response.setHeader(HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    static String resolve(@Nullable final String requested) {
        if (requested != null && VALID_ID.matcher(requested).matches()) {
            return requested;
        }
        return UUID.randomUUID().toString();
    }

    /**
     * The correlation ID of the request being handled on this thread, or null outside a request.
     */
    public static @Nullable String current() {
        return MDC.get(MDC_KEY);
    }

}
