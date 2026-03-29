package io.wiom.enforcement;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Enforcement Service Application
 *
 * Implements ES Build Spec v1.1 APPROVED
 * Service responsible for determining and maintaining enforcement posture for each CSP
 *
 * Architecture: Java 21 + Spring Boot 3.x + namastack-outbox + PostgreSQL
 * Authority: ES Build Spec v1.1 § Agent Rule - sole input to code generation
 */
@SpringBootApplication
@EnableJpaRepositories
@EnableScheduling
@EnableTransactionManagement
public class EnforcementServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EnforcementServiceApplication.class, args);
    }

}