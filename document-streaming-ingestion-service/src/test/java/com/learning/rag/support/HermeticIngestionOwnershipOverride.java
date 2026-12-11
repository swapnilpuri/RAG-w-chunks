package com.learning.rag.support;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.beans.factory.support.RootBeanDefinition;

/**
 * Replaces the production ownership bean definition ({@code ingestionInstanceLock}, which opens the ownership
 * session at startup) with {@link RefusingIngestionOwnership} in hermetic test contexts (REV-B2B-03-R1).
 *
 * <p>This is the only way to run the ingestion service without its single-instance ownership, and it exists
 * only in the test sources: production code has no property or profile that disables ownership. It is
 * deliberately not a {@code @Component}/{@code @Configuration}, so component scanning never picks it up,
 * not even for an application started with {@code SpringApplication} inside the test JVM; it is applied only
 * through {@link HermeticIngestionOwnership} (part of {@link HermeticSpringBootTest}). The replaced factory
 * method is never invoked, so no database connection is attempted.
 */
public final class HermeticIngestionOwnershipOverride implements BeanDefinitionRegistryPostProcessor {

    /** Bean name of the production ownership ({@code IngestionConfig#ingestionInstanceLock}). */
    public static final String OWNERSHIP_BEAN = "ingestionInstanceLock";

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        if (!registry.containsBeanDefinition(OWNERSHIP_BEAN)) {
            throw new IllegalStateException("the production ingestion ownership bean '" + OWNERSHIP_BEAN
                    + "' is missing; the hermetic override has nothing to replace");
        }
        registry.removeBeanDefinition(OWNERSHIP_BEAN);
        registry.registerBeanDefinition(OWNERSHIP_BEAN, new RootBeanDefinition(RefusingIngestionOwnership.class));
    }
}
