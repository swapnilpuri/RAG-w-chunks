package com.rag.learning.demorag.support;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;

/**
 * In a database-free context (the datasource is the unreachable placeholder of
 * {@code application-test.properties}), replaces the production persistence beans that run outside a request's
 * own database work with in-memory doubles: {@code jdbcTraceStore} with {@link RecordingTraceStore} and
 * {@code jdbcAuditLog} with {@link RecordingAuditLog}. So the trace writer and the audit of refused admin calls
 * never open a connection and never resolve the placeholder host (the hermetic egress guard). A database integration test that points the context at a fixture database
 * keeps the JDBC store. Like the ingestion ownership override, this is not a component: it is applied only through
 * {@link HermeticTestProperties}.
 */
public final class HermeticPersistenceOverride implements BeanDefinitionRegistryPostProcessor, EnvironmentAware {

    /** Bean name of the production trace store ({@code JdbcTraceStore}). */
    public static final String STORE_BEAN = "jdbcTraceStore";
    /** Bean name of the production audit log ({@code JdbcAuditLog}). */
    public static final String AUDIT_BEAN = "jdbcAuditLog";
    /** The placeholder host of the database-free test configuration. */
    public static final String PLACEHOLDER_HOST = "hermetic-test-db.invalid";

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        String url = environment == null ? null : environment.getProperty("spring.datasource.url");
        if (url == null || !url.contains("//" + PLACEHOLDER_HOST + ":")) {
            return; // a real (fixture) database: traces are written to it
        }
        replace(registry, STORE_BEAN, RecordingTraceStore.class);
        replace(registry, AUDIT_BEAN, RecordingAuditLog.class);
    }

    private static void replace(BeanDefinitionRegistry registry, String name, Class<?> replacement) {
        if (!registry.containsBeanDefinition(name)) {
            throw new IllegalStateException("the production bean '" + name
                    + "' is missing; the hermetic override has nothing to replace");
        }
        registry.removeBeanDefinition(name);
        registry.registerBeanDefinition(name, new RootBeanDefinition(replacement));
    }
}
