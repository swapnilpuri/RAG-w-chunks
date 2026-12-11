package com.learning.rag.ingestion;

import java.io.IOException;

/**
 * An embedding request was refused because cloud provider calls are not enabled (M1.4, FR-MDL-013,
 * {@code rag.ingestion.provider.cloud-enabled=false}). Nothing was sent to the provider.
 */
public class ProviderDisabledException extends IOException {

    public ProviderDisabledException() {
        super("cloud provider calls are disabled (rag.ingestion.provider.cloud-enabled=false)");
    }
}
