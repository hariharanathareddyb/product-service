package com.example.productservice;

import java.util.List;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.Assert;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class ProductSecurityConfiguration {
    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true")
    SecurityFilterChain cognitoProductApi(HttpSecurity http, UrlBasedCorsConfigurationSource productApiCors)
            throws Exception {
        return http
                .cors(cors -> cors.configurationSource(productApiCors))
                // Authentication is carried by the bearer header, without a login cookie.
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products", "/api/products/{id}",
                                "/api/product-events/status")
                        .hasAuthority("SCOPE_products/read")
                        .requestMatchers(HttpMethod.POST, "/api/products").hasAuthority("SCOPE_products/write")
                        .requestMatchers(HttpMethod.PUT, "/api/products/{id}").hasAuthority("SCOPE_products/write")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/{id}").hasAuthority("SCOPE_products/write")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(server -> server.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "false", matchIfMissing = true)
    SecurityFilterChain existingProductApi(HttpSecurity http) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true")
    JwtDecoder cognitoAccessTokenDecoder(@Value("${app.security.issuer}") String issuer,
            @Value("${app.security.client-id}") String clientId) {
        Assert.hasText(issuer, "COGNITO_ISSUER is required when product security is enabled");
        Assert.hasText(clientId, "COGNITO_CLIENT_ID is required when product security is enabled");
        var decoder = NimbusJwtDecoder.withJwkSetUri(issuer + "/.well-known/jwks.json").build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<String>("token_use", "access"::equals),
                new JwtClaimValidator<String>("client_id", clientId::equals)));
        return decoder;
    }

    @Bean
    @ConditionalOnProperty(name = "app.security.enabled", havingValue = "true")
    UrlBasedCorsConfigurationSource productApiCors(@Value("${app.security.frontend-origin}") String origin) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(origin));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/products", cors);
        source.registerCorsConfiguration("/api/products/**", cors);
        source.registerCorsConfiguration("/api/product-events/status", cors);
        return source;
    }
}
