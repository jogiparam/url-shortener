package com.paramjogi.urlshortener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Nightly housekeeping: expired links stop redirecting but stay in the
 *  table until this job removes them, so the store does not grow forever. */
@Component
public class ExpiredLinkCleanup {

    private static final Logger log = LoggerFactory.getLogger(ExpiredLinkCleanup.class);

    private final UrlShortenerService service;

    public ExpiredLinkCleanup(UrlShortenerService service) {
        this.service = service;
    }

    /** Runs at 3 AM every night and deletes links whose expiry has passed. */
    @Scheduled(cron = "0 0 3 * * *")
    public void cleanUpExpiredLinks() {
        long removed = service.deleteExpired();
        if (removed > 0) {
            log.info("Removed {} expired short link(s)", removed);
        }
    }
}
