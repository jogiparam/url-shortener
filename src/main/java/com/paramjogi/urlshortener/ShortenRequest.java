package com.paramjogi.urlshortener;

/** Request body for POST /api/urls. */
public record ShortenRequest(String url) {
}
