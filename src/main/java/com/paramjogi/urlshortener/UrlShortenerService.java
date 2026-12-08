package com.paramjogi.urlshortener;

import java.net.URI;
import java.security.SecureRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Core logic: validate URLs, mint unique short codes, resolve and count clicks. */
@Service
public class UrlShortenerService {

    private static final String ALPHABET =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 7;
    private static final int MAX_ATTEMPTS = 10;

    private final UrlMappingRepository repository;
    private final SecureRandom random = new SecureRandom();

    public UrlShortenerService(UrlMappingRepository repository) {
        this.repository = repository;
    }

    /** Validates the URL, mints a unique code, and persists the mapping. */
    @Transactional
    public UrlMapping shorten(String url) {
        String normalized = validate(url);
        return repository.save(new UrlMapping(generateUniqueCode(), normalized));
    }

    /** Finds a mapping by code and increments its click count. */
    @Transactional
    public UrlMapping resolve(String code) {
        UrlMapping mapping = repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
        mapping.incrementClicks();
        return repository.save(mapping);
    }

    /** Finds a mapping by code without touching the click count. */
    @Transactional(readOnly = true)
    public UrlMapping getStats(String code) {
        return repository.findByCode(code)
                .orElseThrow(() -> new UrlNotFoundException(code));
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
