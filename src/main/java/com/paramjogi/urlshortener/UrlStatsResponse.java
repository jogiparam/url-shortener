package com.paramjogi.urlshortener;

import java.time.Instant;

/** Response body for GET /api/urls/{code}/stats. */
public record UrlStatsResponse(
        String code, String originalUrl, long clickCount, Instant createdAt,
        Instant lastClickedAt, Instant expiresAt) {

    /** Builds the stats view of a stored mapping. */
    public static UrlStatsResponse from(UrlMapping mapping) {
        return new UrlStatsResponse(
                mapping.getCode(), mapping.getOriginalUrl(),
                mapping.getClickCount(), mapping.getCreatedAt(),
                mapping.getLastClickedAt(), mapping.getExpiresAt());
    }
}
