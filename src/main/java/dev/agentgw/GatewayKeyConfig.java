package dev.agentgw;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class GatewayKeyConfig {

    // Dev only: a new key is generated each time the gateway starts.
    @Bean
    public RSAKey gatewaySigningKey() throws JOSEException {
        return new RSAKeyGenerator(2048)
                .keyUse(KeyUse.SIGNATURE)
                .keyID(UUID.randomUUID().toString())
                .generate();
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey gatewaySigningKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(gatewaySigningKey)));
    }
}