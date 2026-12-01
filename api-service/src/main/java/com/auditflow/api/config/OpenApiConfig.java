package com.auditflow.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    @Bean
    OpenAPI auditFlowOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("AuditFlow AI API")
                        .version("v1")
                        .description("Event-driven invoice and compliance copilot")
                        .license(new License().name("Apache-2.0")));
    }
}
