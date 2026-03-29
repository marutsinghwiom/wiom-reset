package io.wiom.enforcement.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Enforcement Service Configuration
 *
 * From ES Build Spec v1.1 §2B Dependency Declaration
 * Configures required infrastructure dependencies
 */
@Configuration
public class EnforcementServiceConfig {

    /**
     * Clock bean for testability
     * All timestamp generation and duration calculations use Clock, not System.currentTimeMillis()
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * ObjectMapper for JSON serialization
     * Pattern 4: camelCase in Java records, snake_case in JSON wire format
     */
    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
        return mapper;
    }
}