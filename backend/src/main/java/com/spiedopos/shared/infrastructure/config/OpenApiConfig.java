package com.spiedopos.shared.infrastructure.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI spiedoOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("SpiedoPOS API - Rosticería Betty")
                        .description("Contratos de API REST y WebSocket para sistema POS de alta confiabilidad, impresión térmica ESC/POS, Kardex y delivery.")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("SpiedoPOS Architecture Team")
                                .email("soporte@spiedopos.local"))
                        .license(new License().name("Proprietary")));
    }
}
