package dev.agentgw;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({GatewayPolicyProperties.class, LifecycleProperties.class})
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();   // the real clock in production; tests use a fixed one
    }
}