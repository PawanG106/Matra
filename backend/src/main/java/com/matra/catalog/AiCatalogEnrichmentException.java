package com.matra.catalog;

public class AiCatalogEnrichmentException extends RuntimeException {

    public AiCatalogEnrichmentException(String message) {
        super(message);
    }

    public AiCatalogEnrichmentException(String message, Throwable cause) {
        super(message, cause);
    }
}
