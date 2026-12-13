package com.rag.learning.demorag.support;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;

/**
 * In a database-free context (the datasource is the unreachable placeholder of
 * {@code application-test.properties}), replaces the production {@code jdbcTraceStore} with
 * {@link RecordingTraceStore}, so the trace writer never opens a connection and never resolves the placeholder
 * host (the hermetic egress guard). A database integration test that points the context at a fixture database
 * keeps the JDBC store. Like the ingestion ownership override, this is not a component: it is applied only through
 * {@link HermeticTestProperties}.
 */
public final class HermeticTraceStoreOverride implements BeanDefinitionRegistryPostProcessor, EnvironmentAware {

    /** Bean name of the production store ({@code JdbcTraceStore}). */
    public static final String STORE_BEAN = "jdbcTraceStore";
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
        if (!registry.containsBeanDefinition(STORE_BEAN)) {
            throw new IllegalStateException("the production trace store bean '" + STORE_BEAN
                    + "' is missing; the hermetic override has nothing to replace");
        }
        registry.removeBeanDefinition(STORE_BEAN);
        registry.registerBeanDefinition(STORE_BEAN, new RootBeanDefinition(RecordingTraceStore.class));
    }
}
