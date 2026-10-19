package com.matra.catalog;

public class InvalidCatalogItemException extends RuntimeException {

    public InvalidCatalogItemException(String message) {
        super(message);
    }
}
