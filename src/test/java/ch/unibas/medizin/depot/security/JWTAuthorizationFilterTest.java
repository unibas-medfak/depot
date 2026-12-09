package ch.unibas.medizin.depot.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTDecodeException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.SignatureVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.JWTVerifier;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JWTAuthorizationFilterTest {

    private static final String HEADER_VALUE = "synthetic-authorization-value";
    private static final String UNSAFE_DETAIL = "synthetic-exception-detail";

    @ParameterizedTest
    @MethodSource("verificationFailures")
    void logsOnlyACategorizedReason(JWTVerificationException failure, String expectedReason) throws Exception {
        var verifier = mock(JWTVerifier.class);
        when(verifier.verify(HEADER_VALUE)).thenThrow(failure);
        var filter = new JWTAuthorizationFilter(verifier);
        var request = new MockHttpServletRequest("GET", "/list");
        request.addHeader("Authorization", "Bearer " + HEADER_VALUE);
        var response = new MockHttpServletResponse();
        var chain = mock(FilterChain.class);
        var logger = (Logger) LoggerFactory.getLogger(JWTAuthorizationFilter.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);

        try {
            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage())
                        .contains("reason=" + expectedReason)
                        .doesNotContain(HEADER_VALUE, UNSAFE_DETAIL);
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
            SecurityContextHolder.clearContext();
        }
    }

    private static Stream<Arguments> verificationFailures() {
        return Stream.of(
                Arguments.of(new JWTDecodeException(UNSAFE_DETAIL), "malformed_token"),
                Arguments.of(new TokenExpiredException(UNSAFE_DETAIL, Instant.EPOCH), "expired_token"),
                Arguments.of(new SignatureVerificationException(Algorithm.HMAC256("test-only-key"),
                        new IllegalArgumentException(UNSAFE_DETAIL)), "invalid_signature"),
                Arguments.of(new JWTVerificationException(UNSAFE_DETAIL), "invalid_token")
        );
    }
}
