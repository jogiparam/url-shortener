package com.paramjogi.urlshortener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One shortened URL: a short code mapped to its original URL. */
@Entity
@Table(name = "url_mappings")
public class UrlMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 2048)
    private String originalUrl;

    @Column(nullable = false)
    private long clickCount = 0;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    /** Last time the link was visited. Null until the first click. */
    @Column
    private Instant lastClickedAt;

    /** When set, the link stops redirecting after this time. Null = never expires. */
    @Column
    private Instant expiresAt;

    protected UrlMapping() {
        // JPA only
    }

    public UrlMapping(String code, String originalUrl) {
        this(code, originalUrl, null);
    }

    public UrlMapping(String code, String originalUrl, Instant expiresAt) {
        this.code = code;
        this.originalUrl = originalUrl;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public long getClickCount() {
        return clickCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastClickedAt() {
        return lastClickedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    /** Changes when the link stops redirecting. Null = never expires. */
    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }

    /** Counts a visit and stamps when it happened. */
    public void recordClick() {
        clickCount++;
        lastClickedAt = Instant.now();
    }
}
