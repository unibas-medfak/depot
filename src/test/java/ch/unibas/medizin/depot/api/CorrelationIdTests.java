package ch.unibas.medizin.depot.api;

import ch.unibas.medizin.depot.config.DepotProperties;
import ch.unibas.medizin.depot.security.CorrelationIdFilter;
import ch.unibas.medizin.depot.util.DepotUtil;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@NullMarked
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class CorrelationIdTests {

    @Autowired
    private DepotProperties depotProperties;

    @LocalServerPort
    private int port;

    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        webTestClient = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    public void Generates_correlation_id_when_none_is_sent() {
        var correlationId = webTestClient.get().uri("/info")
                .exchange()
                .expectStatus().isOk()
                .returnResult(String.class)
                .getResponseHeaders().getFirst(CorrelationIdFilter.HEADER);

        assertNotNull(correlationId);
        assertDoesNotThrow(() -> UUID.fromString(correlationId));
    }

    @Test
    public void Echoes_valid_correlation_id() {
        webTestClient.get().uri("/info")
                .header(CorrelationIdFilter.HEADER, "client-trace_01.a")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(CorrelationIdFilter.HEADER, "client-trace_01.a");
    }

    @Test
    public void Replaces_malformed_correlation_id() {
        for (var malformed : new String[]{"has space", "inject\"quote", "x".repeat(65)}) {
            var correlationId = webTestClient.get().uri("/info")
                    .header(CorrelationIdFilter.HEADER, malformed)
                    .exchange()
                    .expectStatus().isOk()
                    .returnResult(String.class)
                    .getResponseHeaders().getFirst(CorrelationIdFilter.HEADER);

            assertNotNull(correlationId);
            assertNotEquals(malformed, correlationId);
            assertDoesNotThrow(() -> UUID.fromString(correlationId));
        }
    }

    @Test
    public void Error_from_depot_exception_carries_correlation_id() {
        var correlationId = UUID.randomUUID().toString();
        webTestClient.get().uri("/get?file=does/not/exist.txt")
                .header("Authorization", "Bearer " + token("r"))
                .header(CorrelationIdFilter.HEADER, correlationId)
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().valueEquals(CorrelationIdFilter.HEADER, correlationId)
                .expectBody().jsonPath("$.correlationId").isEqualTo(correlationId);
    }

    @Test
    public void Error_from_spring_mvc_keeps_its_status_and_carries_correlation_id() {
        var correlationId = UUID.randomUUID().toString();
        // A missing parameter must stay a 400 and not fall through to the catch-all 500
        webTestClient.get().uri("/list")
                .header("Authorization", "Bearer " + token("r"))
                .header(CorrelationIdFilter.HEADER, correlationId)
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.correlationId").isEqualTo(correlationId);

        webTestClient.post().uri("/admin/register")
                .contentType(MediaType.APPLICATION_JSON)
                .header(CorrelationIdFilter.HEADER, correlationId)
                .bodyValue("{not json")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.correlationId").isEqualTo(correlationId);
    }

    @Test
    public void Error_from_security_carries_correlation_id() {
        var correlationId = UUID.randomUUID().toString();
        webTestClient.get().uri("/delete?path=whatever")
                .header("Authorization", "Bearer " + token("r"))
                .header(CorrelationIdFilter.HEADER, correlationId)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.correlationId").isEqualTo(correlationId);
    }

    @Test
    public void Audit_log_entry_carries_correlation_id() throws IOException {
        var correlationId = UUID.randomUUID().toString();
        webTestClient.get().uri("/list?path=")
                .header("Authorization", "Bearer " + token("r"))
                .header(CorrelationIdFilter.HEADER, correlationId)
                .exchange()
                .expectStatus().isOk();

        var logFile = depotProperties.getBaseDirectory().resolve("tenant_a").resolve(DepotUtil.LOGFILE_NAME);
        assertTrue(Files.readAllLines(logFile).stream().anyMatch(line -> line.contains("[" + correlationId + "] LIST ")),
                "no LIST audit entry with correlation ID " + correlationId);
    }

    @Test
    public void Header_is_documented_in_openapi() {
        webTestClient.get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/list'].get.parameters[?(@.name == 'X-Correlation-ID' && @.in == 'header')]").exists()
                .jsonPath("$.paths['/put'].post.parameters[?(@.name == 'X-Correlation-ID' && @.in == 'header')]").exists();
    }

    private String token(String mode) {
        return JWT.create()
                .withIssuer("depot")
                .withClaim("tenant", "tenant_a")
                .withClaim("realm", "correlation_realm")
                .withClaim("mode", mode)
                .withSubject("correlation_subject")
                .withExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS))
                .sign(Algorithm.HMAC256(Objects.requireNonNull(depotProperties.getJwtSecret())));
    }

}
