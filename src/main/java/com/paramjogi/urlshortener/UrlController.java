package com.paramjogi.urlshortener;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UrlController {

    private final UrlShortenerService service;
    private final String baseUrl;

    public UrlController(UrlShortenerService service,
                         @Value("${app.base-url:http://localhost:8080}") String baseUrl) {
        this.service = service;
        this.baseUrl = baseUrl.endsWith("/")
                ? baseUrl.substring(0, baseUrl.length() - 1)
                : baseUrl;
    }

    /**
     * Shorten a URL. Body: {"url": "https://...", "customCode": "my-link",
     * "expiresInDays": 30} — returns 201 with the short link.
     */
    @PostMapping("/api/urls")
    public ResponseEntity<ShortenResponse> shorten(@RequestBody ShortenRequest request) {
        Instant expiresAt = request.expiresInDays() == null
                ? null
                : Instant.now().plus(Duration.ofDays(request.expiresInDays()));
        UrlMapping mapping = service.shorten(request.url(), request.customCode(), expiresAt);
        ShortenResponse response = new ShortenResponse(
                mapping.getCode(), baseUrl + "/" + mapping.getCode(), mapping.getOriginalUrl());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Redirect a short code to its original URL (302) and count the click. */
    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        UrlMapping mapping = service.resolve(code);
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(URI.create(mapping.getOriginalUrl()));
        return new ResponseEntity<>(headers, HttpStatus.FOUND);
    }

    /** Stats for a code: original URL, click count, creation and expiry time. */
    @GetMapping("/api/urls/{code}/stats")
    public UrlStatsResponse stats(@PathVariable String code) {
        return UrlStatsResponse.from(service.getStats(code));
    }

    /** Lists stored links, newest first. Query params: ?page=0&size=20 (size max 100). */
    @GetMapping("/api/urls")
    public UrlListResponse list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<UrlMapping> result = service.list(page, size);
        return new UrlListResponse(
                result.map(UrlStatsResponse::from).getContent(),
                result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    /** Most-clicked links, highest first. Query param: ?limit=10 (max 100). */
    @GetMapping("/api/urls/top")
    public List<UrlStatsResponse> topLinks(@RequestParam(defaultValue = "10") int limit) {
        return service.topLinks(limit).stream().map(UrlStatsResponse::from).toList();
    }

    /** Searches stored links by code or original URL substring, newest first. Query param: ?q=example&page=0&size=20. */
    @GetMapping("/api/urls/search")
    public UrlListResponse search(
            @RequestParam String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<UrlMapping> result = service.search(q, page, size);
        return new UrlListResponse(
                result.map(UrlStatsResponse::from).getContent(),
                result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    /** Delete a short link. Returns 204; unknown codes return 404. */
    @DeleteMapping("/api/urls/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String code) {
        service.delete(code);
    }

    /** Changes a link's expiry. Body: {"expiresInDays": 30}; null clears it so the link never expires. */
    @PatchMapping("/api/urls/{code}")
    public UrlStatsResponse updateExpiry(
            @PathVariable String code, @RequestBody UpdateExpiryRequest request) {
        return UrlStatsResponse.from(service.updateExpiry(code, request.expiresInDays()));
    }

    /** Deactivates a link immediately — it stops redirecting from now on. */
    @PostMapping("/api/urls/{code}/deactivate")
    public UrlStatsResponse deactivate(@PathVariable String code) {
        return UrlStatsResponse.from(service.deactivate(code));
    }

    /** Deletes every expired link and reports how many were removed. */
    @DeleteMapping("/api/urls/expired")
    public Map<String, Long> purgeExpired() {
        return Map.of("deleted", service.deleteExpired());
    }
}
