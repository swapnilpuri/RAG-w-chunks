package com.rag.learning.demorag.isolation;

import com.rag.learning.demorag.support.HermeticTestProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TEST-003: every Spring Boot context test in this module uses the hermetic configuration
 * automatically, through {@link HermeticTestProperties} (usually via {@code @HermeticSpringBootTest}).
 * A new {@code @SpringBootTest} without it fails this test.
 */
class HermeticTestCoverageTest {

    @Test
    void everySpringBootTestIsHermetic() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return beanDefinition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter(new AnnotationTypeFilter(SpringBootTest.class, true, true));

        List<Class<?>> contextTests = new java.util.ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.rag.learning.demorag")) {
            contextTests.add(Class.forName(candidate.getBeanClassName()));
        }

        assertThat(contextTests).extracting(Class::getSimpleName)
                .contains("DemoragApplicationTests", "HermeticContextIsolationTest",
                        "DebugEndpointsDefaultProfileTest", "DebugEndpointsDevProfileTest");
        assertThat(contextTests).allSatisfy(type -> assertThat(
                MergedAnnotations.from(type, MergedAnnotations.SearchStrategy.TYPE_HIERARCHY)
                        .isPresent(HermeticTestProperties.class))
                .as("%s must use @HermeticSpringBootTest or @HermeticTestProperties", type.getName())
                .isTrue());
    }
}
