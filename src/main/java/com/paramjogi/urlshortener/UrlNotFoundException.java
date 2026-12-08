package com.paramjogi.urlshortener;

/** Thrown when no mapping exists for a short code (mapped to HTTP 404). */
public class UrlNotFoundException extends RuntimeException {

    public UrlNotFoundException(String code) {
        super("No URL found for code: " + code);
    }
}
