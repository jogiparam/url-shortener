package com.paramjogi.urlshortener;

/**
 * Request body for POST /api/urls. {@code customCode} is optional: when
 * present it is used as the short code instead of a generated one.
 */
public record ShortenRequest(String url, String customCode) {
}
