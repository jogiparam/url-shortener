package com.paramjogi.urlshortener;

/** Thrown when a requested custom code fails validation (mapped to HTTP 400). */
public class InvalidCodeException extends RuntimeException {

    public InvalidCodeException(String message) {
        super(message);
    }
}
