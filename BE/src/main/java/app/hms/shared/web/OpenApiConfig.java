package app.hms.shared.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** API metadata. UzimaLedger is the product; SalamaMama is its maternal-care module. */
@Configuration
class OpenApiConfig {
    @Bean
    OpenAPI uzimaLedgerOpenApi() {
        return new OpenAPI()
                .info(new Info().title("UzimaLedger API").version("v1")
                        .description("Hospital management with SalamaMama maternal care, eTIMS fiscalization and an optional HRMS & Payroll add-on. "
                                + "Features are gated per facility by subscription (see /api/v1/entitlements/me); gated endpoints answer 403 when not subscribed. "
                                + "Clinical decision support only: clinicians remain responsible for all decisions."))
                .components(new Components().addSecuritySchemes("bearer",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList("bearer"));
    }
}
