package com.paramjogi.urlshortener;

/**
 * Request body for POST /api/urls. {@code customCode} is optional: when
 * present it is used as the short code instead of a generated one.
 * {@code expiresInDays} is optional: when present the link stops redirecting
 * that many days after creation.
 */
public record ShortenRequest(String url, String customCode, Integer expiresInDays) {
}
