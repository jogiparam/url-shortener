package com.paramjogi.urlshortener;

import java.time.Instant;

/** Response body for GET /api/urls/{code}/stats. */
public record UrlStatsResponse(
        String code, String originalUrl, long clickCount, Instant createdAt, Instant expiresAt) {
}
