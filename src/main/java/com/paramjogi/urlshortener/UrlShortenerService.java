package com.paramjogi.urlshortener;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Core logic: validate URLs, mint unique short codes, resolve and count clicks. */
@Service
public class UrlShortenerService {

    private static final String ALPHABET =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 7;
    private static final int MAX_ATTEMPTS = 10;
    /** Custom codes: 3-30 chars of letters, digits, '-' or '_'. */
    private static final java.util.regex.Pattern CUSTOM_CODE_PATTERN =
            java.util.regex.Pattern.compile("[a-zA-Z0-9_-]{3,30}");

    private final UrlMappingRepository repository;
    private final SecureRandom random = new SecureRandom();
    /** Host this service answers on, from app.base-url; null when unparseable. */
    private final String selfHost;

    public UrlShortenerService(UrlMappingRepository repository,
                               @Value("${app.base-url:http://localhost:8080}") String baseUrl) {
        this.repository = repository;
        String host = null;
        try {
            host = URI.create(baseUrl).getHost();
        } catch (IllegalArgumentException ignored) {
            // Unparseable base URL: skip the self-link check.
        }
        this.selfHost = host;
    }

    /** Validates the URL, mints a unique code, and persists the mapping. */
    @Transactional
    public UrlMapping shorten(String url) {
        return shorten(url, null, null);
    }

    /**
     * Validates the URL and persists the mapping under the requested custom
     * code when one is given, otherwise a generated code.
     */
    @Transactional
    public UrlMapping shorten(String url, String customCode) {
        return shorten(url, customCode, null);
    }

    /**
     * Validates the URL and persists the mapping, expiring at {@code expiresAt}
     * when one is given. A custom code is used when provided, otherwise a
     * generated code.
     */
    @Transactional
    public UrlMapping shorten(String url, String customCode, Instant expiresAt) {
        String normalized = validate(url);
        rejectSelfUrl(normalized);
        if (expiresAt != null && !expiresAt.isAfter(Instant.now())) {
            throw new InvalidUrlException("Expiry must be in the future");
        }
        String code = customCode == null || customCode.isBlank()
                ? generateUniqueCode()
                : claimCustomCode(customCode);
        return repository.save(new UrlMapping(code, normalized, expiresAt));
    }

    /** Finds a mapping by code and increments its click count. Expired links behave as not found. */
    @Transactional
    public UrlMapping resolve(String code) {
        UrlMapping mapping = repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
        if (mapping.isExpired()) {
            throw new UrlNotFoundException(code);
        }
        mapping.recordClick();
        return repository.save(mapping);
    }

    /** Finds a mapping by code without touching the click count. */
    @Transactional(readOnly = true)
    public UrlMapping getStats(String code) {
        return repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
    }

    /** Lists stored links, newest first. Page is 0-based; size is capped at 100. */
    @Transactional(readOnly = true)
    public Page<UrlMapping> list(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page must be 0 or greater");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Size must be between 1 and 100");
        }
        return repository.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(page, size));
    }

    /** Most-clicked links, highest first. Limit is capped at 100. */
    @Transactional(readOnly = true)
    public List<UrlMapping> topLinks(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Limit must be between 1 and 100");
        }
        return repository.findAllByOrderByClickCountDescIdDesc(PageRequest.of(0, limit))
                .getContent();
    }

    /** Searches links by code or original URL substring, newest first. Page is 0-based; size is capped at 100. */
    @Transactional(readOnly = true)
    public Page<UrlMapping> search(String query, int page, int size) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("Search query must not be empty");
        }
        if (page < 0) {
            throw new IllegalArgumentException("Page must be 0 or greater");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Size must be between 1 and 100");
        }
        String term = query.trim();
        return repository
                .findByCodeContainingIgnoreCaseOrOriginalUrlContainingIgnoreCaseOrderByCreatedAtDescIdDesc(
                        term, term, PageRequest.of(page, size));
    }

    /** Deletes a mapping by code. */
    @Transactional
    public void delete(String code) {
        UrlMapping mapping = repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
        repository.delete(mapping);
    }

    /** Deletes every link whose expiry has passed; returns how many were removed. */
    @Transactional
    public long deleteExpired() {
        return repository.deleteByExpiresAtBefore(Instant.now());
    }

    /**
     * Changes a link's expiry. {@code expiresInDays} null clears the expiry
     * so the link never expires; a value must be positive.
     */
    @Transactional
    public UrlMapping updateExpiry(String code, Integer expiresInDays) {
        UrlMapping mapping = repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
        Instant expiresAt = null;
        if (expiresInDays != null) {
            if (expiresInDays <= 0) {
                throw new InvalidUrlException("Expiry must be in the future");
            }
            expiresAt = Instant.now().plus(Duration.ofDays(expiresInDays));
        }
        mapping.setExpiresAt(expiresAt);
        return repository.save(mapping);
    }

    /**
     * Deactivates a link immediately: it stops redirecting from now on.
     * Returns the updated mapping.
     */
    @Transactional
    public UrlMapping deactivate(String code) {
        UrlMapping mapping = repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
        // A second in the past, so resolve() treats it as expired right away.
        mapping.setExpiresAt(Instant.now().minusSeconds(1));
        return repository.save(mapping);
    }

    /**
     * Rejects URLs that point back at this service — shortening one of our
     * own short links would redirect in a loop.
     */
    private void rejectSelfUrl(String url) {
        if (selfHost == null) {
            return;
        }
        String host = URI.create(url).getHost();
        if (host != null && host.equalsIgnoreCase(selfHost)) {
            throw new InvalidUrlException("Cannot shorten a URL from this service itself");
        }
    }

    /** Validates a requested custom code and claims it, or throws. */
    private String claimCustomCode(String customCode) {
        String code = customCode.trim();
        if (!CUSTOM_CODE_PATTERN.matcher(code).matches()) {
            throw new InvalidCodeException(
                    "Custom code must be 3-30 characters of letters, digits, '-' or '_'");
        }
        if (repository.existsByCode(code)) {
            throw new CodeAlreadyTakenException(code);
        }
        return code;
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String code = randomCode();
            if (!repository.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException(
                "Could not generate a unique short code after " + MAX_ATTEMPTS + " attempts");
    }

    private String randomCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** Returns the trimmed URL if valid, otherwise throws InvalidUrlException. */
    static String validate(String url) {
        if (url == null || url.isBlank()) {
            throw new InvalidUrlException("URL must not be empty");
        }
        String trimmed = url.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw new InvalidUrlException("Malformed URL: " + trimmed);
        }
        String scheme = uri.getScheme();
        if (scheme == null
                || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new InvalidUrlException("URL must start with http:// or https://");
        }
        if (uri.getHost() == null) {
            throw new InvalidUrlException("URL must have a host");
        }
        return trimmed;
    }
}
