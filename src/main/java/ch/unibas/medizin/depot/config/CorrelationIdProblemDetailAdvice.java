package ch.unibas.medizin.depot.config;

import ch.unibas.medizin.depot.security.CorrelationIdFilter;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Adds the request's correlation ID to every problem detail response, whichever handler built it,
 * so a client can quote it when reporting an error.
 */
@RestControllerAdvice
@NullMarked
public class CorrelationIdProblemDetailAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(final MethodParameter returnType, final Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public @Nullable Object beforeBodyWrite(@Nullable final Object body, final MethodParameter returnType, final MediaType selectedContentType,
                                            final Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                            final ServerHttpRequest request, final ServerHttpResponse response) {
        if (body instanceof ProblemDetail problemDetail) {
            final var correlationId = CorrelationIdFilter.current();
            if (correlationId != null) {
                problemDetail.setProperty(CorrelationIdFilter.MDC_KEY, correlationId);
            }
        }
        return body;
    }

}
