package dev.agentgw;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;

@Configuration
@EnableConfigurationProperties(GatewayPolicyProperties.class)
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();   // the real clock in production; tests use a fixed one
    }
}