package dev.agentgw;

import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class ToolsSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain toolsFilterChain(
            HttpSecurity http,
            RSAKey gatewaySigningKey,
            RevocationStore revocationStore,
            AuditingAuthenticationEntryPoint entryPoint,
            AuditingAccessDeniedHandler deniedHandler,
            @Value("${gateway.issuer}") String issuer,
            @Value("${tools.audience:tickets-api}") String audience) throws Exception {

        // Verifies signatures with the gateway's PUBLIC key only.
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withPublicKey(gatewaySigningKey.toRSAPublicKey()).build();

        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new DelegationTokenValidator(audience, revocationStore));
        decoder.setJwtValidator(validator);

        http
            .securityMatcher("/tools/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/tools/tickets/**").hasAuthority("SCOPE_tickets:read")
                .requestMatchers(HttpMethod.POST, "/tools/tickets/**").hasAuthority("SCOPE_tickets:comment")
                .anyRequest().denyAll())
            .oauth2ResourceServer(oauth -> oauth
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(deniedHandler)
                .jwt(jwt -> jwt.decoder(decoder)));

        return http.build();
    }
}