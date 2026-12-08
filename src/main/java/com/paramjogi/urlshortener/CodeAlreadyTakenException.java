package com.paramjogi.urlshortener;

/** Thrown when a requested custom code is already taken (mapped to HTTP 409). */
public class CodeAlreadyTakenException extends RuntimeException {

    public CodeAlreadyTakenException(String code) {
        super("Short code already taken: " + code);
    }
}
