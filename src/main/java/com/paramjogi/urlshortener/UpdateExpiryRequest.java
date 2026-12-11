package com.paramjogi.urlshortener;

/** Body for PATCH /api/urls/{code}: {"expiresInDays": 30} — null clears the expiry. */
public record UpdateExpiryRequest(Integer expiresInDays) {}
