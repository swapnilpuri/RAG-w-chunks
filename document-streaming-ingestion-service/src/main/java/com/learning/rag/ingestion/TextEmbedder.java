package com.learning.rag.ingestion;

import java.io.IOException;

/** The embedding provider as the ingestion pipeline sees it (implemented by the Gemini client). */
@FunctionalInterface
public interface TextEmbedder {
    float[] embed(String text) throws IOException;
}
