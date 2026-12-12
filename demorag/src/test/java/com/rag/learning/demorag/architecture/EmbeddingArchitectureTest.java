package com.rag.learning.demorag.architecture;

import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.core.embedding.GeminiEmbeddingClient;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ARCH-003 (M2, ADR-0003): one embedding implementation is used by the ingestion and query paths. No main
 * source file of this service may contain HTTP embedding code; the service's {@link EmbeddingService} only
 * delegates to {@code rag-core}'s {@link GeminiEmbeddingClient}.
 */
class EmbeddingArchitectureTest {

    /** OkHttp, the Gemini key header or a hand-built HTTP request: the markers of an embedding HTTP client. */
    private static final Pattern HTTP_EMBEDDING_CODE = Pattern.compile(
            "import\\s+okhttp3\\.|OkHttpClient|x-goog-api-key|new\\s+Request\\.Builder");

    @Test
    void noMainSourceFileContainsHttpEmbeddingCode() throws IOException {
        Path main = Path.of(System.getProperty("hermetic.module.basedir", "."), "src", "main", "java");
        assertThat(main).isDirectory();
        List<Path> offenders;
        try (Stream<Path> files = Files.walk(main)) {
            offenders = files.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try {
                    return HTTP_EMBEDDING_CODE.matcher(Files.readString(p)).find();
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }).toList();
        }
        assertThat(offenders).as("HTTP embedding code outside rag-core").isEmpty();
    }

    @Test
    void theServiceAdapterDelegatesToTheSharedClient() {
        List<Field> fields = Stream.of(EmbeddingService.class.getDeclaredFields())
                .filter(f -> !Modifier.isStatic(f.getModifiers())).toList();
        assertThat(fields).singleElement().extracting(Field::getType).isEqualTo(GeminiEmbeddingClient.class);
    }

    @Test
    void thePatternDetectsAnEmbeddedHttpClient() {
        // Negative control: the check must recognise the code it forbids.
        assertThat(HTTP_EMBEDDING_CODE.matcher("import okhttp3.OkHttpClient;").find()).isTrue();
        assertThat(HTTP_EMBEDDING_CODE.matcher(".addHeader(\"x-goog-api-key\", k)").find()).isTrue();
        assertThat(HTTP_EMBEDDING_CODE.matcher("return client.generateEmbedding(text);").find()).isFalse();
    }
}
