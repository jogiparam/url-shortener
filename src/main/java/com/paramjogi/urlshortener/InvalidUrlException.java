package com.paramjogi.urlshortener;

/** Thrown when a submitted URL fails validation (mapped to HTTP 400). */
public class InvalidUrlException extends RuntimeException {

    public InvalidUrlException(String message) {
        super(message);
    }
}
