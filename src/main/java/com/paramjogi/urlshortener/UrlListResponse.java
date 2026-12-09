package com.paramjogi.urlshortener;

import java.util.List;

/** Paged response body for GET /api/urls. */
public record UrlListResponse(
        List<UrlStatsResponse> links, int page, int size, long totalElements, int totalPages) {
}
