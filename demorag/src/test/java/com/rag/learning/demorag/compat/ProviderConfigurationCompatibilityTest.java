package com.rag.learning.demorag.compat;

import com.google.genai.Client;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiConnectionProperties;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionAutoConfiguration;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionProperties;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingAutoConfiguration;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingProperties;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.util.ClassUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-004a (CP-2A-03, HD-16): the production Spring AI provider configuration binds to the same provider,
 * models and authentication mode under Spring AI 2.0.3 as it did under 1.1.0-M3.
 *
 * <p>The real Google GenAI auto-configurations run here, fed with every {@code spring.ai.*} entry of the
 * packaged {@code application.properties} (the API key placeholder resolves to a dummy value). Building
 * the clients makes no request: the test JVM denies all non-loopback name resolution, and the test-evidence
 * check fails the build if any lookup other than the deliberate probes is denied. No model is called.
 */
class ProviderConfigurationCompatibilityTest {

    private static final String DUMMY_KEY = "hermetic-test-dummy-not-a-key";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    SpringAiRetryAutoConfiguration.class,
                    ToolCallingAutoConfiguration.class,
                    GoogleGenAiChatAutoConfiguration.class,
                    GoogleGenAiEmbeddingConnectionAutoConfiguration.class,
                    GoogleGenAiTextEmbeddingAutoConfiguration.class))
            .withPropertyValues("GOOGLE_API_KEY=" + DUMMY_KEY)
            .withPropertyValues(productionSpringAiProperties());

    @Test
    void chatModelKeepsTheConfiguredGeminiModelAndTemperature() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(GoogleGenAiChatModel.class);
            GoogleGenAiChatModel chat = context.getBean(GoogleGenAiChatModel.class);
            assertThat(chat.getOptions().getModel()).isEqualTo("gemini-2.5-flash");
            assertThat(chat.getOptions().getTemperature()).isEqualTo(0.5);
            assertThat(context.getBeanNamesForType(ChatModel.class)).containsExactly("googleGenAiChatModel");
        });
    }

    @Test
    void chatClientUsesTheGeminiDeveloperApiWithAnApiKeyNotVertexAi() {
        runner.run(context -> {
            GoogleGenAiConnectionProperties connection = context.getBean(GoogleGenAiConnectionProperties.class);
            assertThat(connection.getApiKey()).isEqualTo(DUMMY_KEY);
            assertThat(connection.isVertexAi()).isFalse();
            assertThat(connection.getProjectId()).isNull();
            assertThat(connection.getLocation()).isNull();
            assertThat(context.getBean(Client.class).vertexAI())
                    .as("API-key (Gemini Developer API) mode, as before the upgrade")
                    .isFalse();
        });
    }

    @Test
    void textEmbeddingModelKeepsGeminiEmbedding001WithTheProviderDefaultDimension() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(GoogleGenAiTextEmbeddingModel.class);
            assertThat(context.getBeanNamesForType(EmbeddingModel.class)).hasSize(1);
            GoogleGenAiTextEmbeddingProperties embedding = context.getBean(GoogleGenAiTextEmbeddingProperties.class);
            assertThat(embedding.getOptions().getModel()).isEqualTo("gemini-embedding-001");
            assertThat(embedding.getOptions().getDimensions())
                    .as("no output-dimension override: gemini-embedding-001 keeps its 3072 default")
                    .isNull();
            GoogleGenAiEmbeddingConnectionProperties connection =
                    context.getBean(GoogleGenAiEmbeddingConnectionProperties.class);
            assertThat(connection.getApiKey()).isEqualTo(DUMMY_KEY);
            assertThat(connection.isVertexAi()).isFalse();
        });
    }

    @Test
    void noImageCapabilityIsAddedByTheUpgrade() {
        // Spring AI 2.x auto-configuration knows a Google GenAI image model, but its module is an optional
        // dependency that this application does not declare, so the image auto-configuration never applies.
        assertThat(ClassUtils.isPresent("org.springframework.ai.google.genai.image.GoogleGenAiImageModel",
                getClass().getClassLoader())).isFalse();
        runner.run(context -> assertThat(context.getBeanNamesForType(ImageModel.class)).isEmpty());
    }

    /** Every spring.ai.* entry of the packaged application.properties, as "key=value". */
    private static String[] productionSpringAiProperties() {
        try {
            Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
            assertThat(properties.getProperty("spring.application.name")).isEqualTo("demorag");
            List<String> pairs = new ArrayList<>();
            for (String name : properties.stringPropertyNames()) {
                if (name.startsWith("spring.ai.")) {
                    pairs.add(name + "=" + properties.getProperty(name));
                }
            }
            assertThat(pairs).isNotEmpty();
            return pairs.toArray(String[]::new);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
