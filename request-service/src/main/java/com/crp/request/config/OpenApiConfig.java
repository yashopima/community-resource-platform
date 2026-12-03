package com.crp.request.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI requestOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Request Service API")
                .version("1.0.0")
                .description("Registers recipient organizations and records their donation requests. "
                        + "Stock reservation is delegated to Inventory Service over REST."));
    }
}
