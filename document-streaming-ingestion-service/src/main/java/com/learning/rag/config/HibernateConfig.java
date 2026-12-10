package com.learning.rag.config;


import org.hibernate.type.SqlTypes;
// SEC-004a: Spring Boot 4 moved the Hibernate auto-configuration into spring-boot-hibernate (same contract).
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HibernateConfig {

    /**
     * Register custom JDBC type for pgvector
     */
    @Bean
    public HibernatePropertiesCustomizer hibernatePropertiesCustomizer() {
        return hibernateProperties -> {
            hibernateProperties.put(
                "hibernate.type.preferred_jdbc_type_for_array", 
                SqlTypes.ARRAY
            );
        };
    }
}