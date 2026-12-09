package com.rag.learning.demorag.config;

import com.rag.learning.db.contract.SchemaContract;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * M1.1-C (DEF-004, HD-01): the Spring AI vector-store dimension setting must agree with the single
 * authoritative embedding dimension of the schema contract (3072). A different value stops the service;
 * nothing is truncated, padded or re-embedded.
 */
@Component
public class EmbeddingDimensionGuard {

    public EmbeddingDimensionGuard(
            @Value("${spring.ai.vectorstore.pgvector.dimensions:" + SchemaContract.EMBEDDING_DIMENSIONS + "}") int vectorStoreDimensions) {
        if (vectorStoreDimensions != SchemaContract.EMBEDDING_DIMENSIONS) {
            throw new IllegalStateException("spring.ai.vectorstore.pgvector.dimensions is " + vectorStoreDimensions
                    + " but the schema contract dimension is " + SchemaContract.EMBEDDING_DIMENSIONS
                    + "; remove the setting or set it to " + SchemaContract.EMBEDDING_DIMENSIONS);
        }
    }
}
