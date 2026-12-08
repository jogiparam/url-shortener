package com.paramjogi.urlshortener;

/** Response body for POST /api/urls. */
public record ShortenResponse(String code, String shortUrl, String originalUrl) {
}
