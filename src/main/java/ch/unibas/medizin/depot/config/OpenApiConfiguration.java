package ch.unibas.medizin.depot.config;

import ch.unibas.medizin.depot.security.CorrelationIdFilter;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {

    // CorrelationIdFilter applies to every endpoint, so the header is documented on all of them
    @Bean
    public GlobalOperationCustomizer correlationIdHeaderCustomizer() {
        return (operation, handlerMethod) -> {
            final var alreadyDocumented = operation.getParameters() != null && operation.getParameters().stream()
                    .anyMatch(parameter -> CorrelationIdFilter.HEADER.equalsIgnoreCase(parameter.getName()));
            if (!alreadyDocumented) {
                operation.addParametersItem(new HeaderParameter()
                        .name(CorrelationIdFilter.HEADER)
                        .required(false)
                        .description("Optional correlation ID for request tracing (1-64 characters of A-Z, a-z, 0-9, '.', '_', '-'; "
                                + "otherwise a UUID is generated). Echoed in the response header and in the correlationId of error responses.")
                        .schema(new StringSchema().pattern("^[A-Za-z0-9._-]{1,64}$").example("a1b2c3d4-e5f6-7890-abcd-ef1234567890")));
            }
            return operation;
        };
    }

}
