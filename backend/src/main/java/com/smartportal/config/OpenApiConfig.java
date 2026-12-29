package com.smartportal.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String SCHEME = "Authorization";

    @Bean
    public OpenAPI openApi(PortalProperties props) {
        return new OpenAPI()
                .info(new Info().title("Smart Portal API").version("1.7.0").description(props.getBrand()))
                .addSecurityItem(new SecurityRequirement().addList(SCHEME))
                .components(new io.swagger.v3.oas.models.Components().addSecuritySchemes(SCHEME,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }
}
