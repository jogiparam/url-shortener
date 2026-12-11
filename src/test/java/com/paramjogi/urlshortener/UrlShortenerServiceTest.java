package com.paramjogi.urlshortener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;

import java.util.List;

@DataJpaTest
@Import(UrlShortenerService.class)
class UrlShortenerServiceTest {

    @Autowired
    private UrlShortenerService service;

    @Autowired
    private UrlMappingRepository repository;

    @Test
    void shortenPersistsMappingWithSevenCharCode() {
        UrlMapping mapping = service.shorten("https://www.example.com/a/very/long/url");

        assertThat(mapping.getCode()).hasSize(7).matches("[a-zA-Z0-9]+");
        assertThat(mapping.getOriginalUrl()).isEqualTo("https://www.example.com/a/very/long/url");
        assertThat(mapping.getClickCount()).isZero();
        assertThat(mapping.getCreatedAt()).isNotNull();
        assertThat(repository.findByCode(mapping.getCode())).isPresent();
    }

    @Test
    void shortenUsesRequestedCustomCode() {
        UrlMapping mapping = service.shorten("https://www.example.com/", "my-link");

        assertThat(mapping.getCode()).isEqualTo("my-link");
        assertThat(repository.findByCode("my-link")).isPresent();
    }

    @Test
    void shortenRejectsTakenCustomCode() {
        service.shorten("https://www.example.com/one", "taken");

        assertThatThrownBy(() -> service.shorten("https://www.example.com/two", "taken"))
                .isInstanceOf(CodeAlreadyTakenException.class);
    }

    @Test
    void shortenRejectsInvalidCustomCodes() {
        assertThatThrownBy(() -> service.shorten("https://www.example.com/", "ab"))
                .isInstanceOf(InvalidCodeException.class);
        assertThatThrownBy(() -> service.shorten("https://www.example.com/", "has space"))
                .isInstanceOf(InvalidCodeException.class);
        assertThatThrownBy(() -> service.shorten("https://www.example.com/", "bad/code"))
                .isInstanceOf(InvalidCodeException.class);
        assertThatThrownBy(
                        () -> service.shorten("https://www.example.com/", "a".repeat(31)))
                .isInstanceOf(InvalidCodeException.class);
    }

    @Test
    void shortenGeneratesUniqueCodesForSameUrl() {
        UrlMapping first = service.shorten("https://www.example.com/");
        UrlMapping second = service.shorten("https://www.example.com/");

        assertThat(second.getCode()).isNotEqualTo(first.getCode());
    }

    @Test
    void shortenRejectsNonHttpUrls() {
        assertThatThrownBy(() -> service.shorten("ftp://example.com/file"))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void shortenRejectsMalformedAndBlankUrls() {
        assertThatThrownBy(() -> service.shorten("not a url"))
                .isInstanceOf(InvalidUrlException.class);
        assertThatThrownBy(() -> service.shorten("https://"))
                .isInstanceOf(InvalidUrlException.class);
        assertThatThrownBy(() -> service.shorten("  "))
                .isInstanceOf(InvalidUrlException.class);
        assertThatThrownBy(() -> service.shorten(null))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void resolveThrowsForExpiredLink() {
        UrlMapping mapping = repository.save(new UrlMapping("expired1",
                "https://www.example.com/", java.time.Instant.now().minusSeconds(1)));

        assertThatThrownBy(() -> service.resolve(mapping.getCode()))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void resolveWorksBeforeExpiry() {
        UrlMapping mapping = service.shorten(
                "https://www.example.com/", null, java.time.Instant.now().plusSeconds(3600));

        UrlMapping resolved = service.resolve(mapping.getCode());

        assertThat(resolved.getClickCount()).isEqualTo(1);
    }

    @Test
    void shortenRejectsPastExpiry() {
        assertThatThrownBy(() -> service.shorten(
                        "https://www.example.com/", null, java.time.Instant.now().minusSeconds(1)))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void shortenRejectsUrlsPointingAtThisService() {
        assertThatThrownBy(() -> service.shorten("http://localhost:8080/abc1234"))
                .isInstanceOf(InvalidUrlException.class);
        assertThatThrownBy(() -> service.shorten("http://localhost:8080/api/urls"))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void resolveIncrementsClickCount() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        service.resolve(mapping.getCode());
        service.resolve(mapping.getCode());

        assertThat(service.getStats(mapping.getCode()).getClickCount()).isEqualTo(2);
    }

    @Test
    void resolveThrowsForUnknownCode() {
        assertThatThrownBy(() -> service.resolve("nope123"))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void getStatsDoesNotIncrementClicks() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        UrlMapping stats = service.getStats(mapping.getCode());

        assertThat(stats.getOriginalUrl()).isEqualTo("https://www.example.com/");
        assertThat(stats.getClickCount()).isZero();
        assertThat(stats.getCreatedAt()).isNotNull();
    }

    @Test
    void resolveStampsLastClickedAt() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        assertThat(service.getStats(mapping.getCode()).getLastClickedAt()).isNull();

        UrlMapping resolved = service.resolve(mapping.getCode());

        assertThat(resolved.getClickCount()).isEqualTo(1);
        assertThat(resolved.getLastClickedAt()).isNotNull();
        assertThat(resolved.getLastClickedAt()).isAfterOrEqualTo(mapping.getCreatedAt());
    }

    @Test
    void getStatsDoesNotStampLastClickedAt() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        UrlMapping stats = service.getStats(mapping.getCode());

        assertThat(stats.getLastClickedAt()).isNull();
    }

    @Test
    void deleteExpiredRemovesOnlyExpiredLinks() {
        repository.save(new UrlMapping("gone123",
                "https://www.example.com/gone", java.time.Instant.now().minusSeconds(1)));
        UrlMapping live = service.shorten(
                "https://www.example.com/live", null, java.time.Instant.now().plusSeconds(3600));
        UrlMapping permanent = service.shorten("https://www.example.com/forever");

        long removed = service.deleteExpired();

        assertThat(removed).isEqualTo(1);
        assertThat(repository.findByCode("gone123")).isEmpty();
        assertThat(repository.findByCode(live.getCode())).isPresent();
        assertThat(repository.findByCode(permanent.getCode())).isPresent();
    }

    @Test
    void deleteExpiredRemovesNothingWhenNoLinksExpired() {
        service.shorten("https://www.example.com/");

        assertThat(service.deleteExpired()).isZero();
    }

    @Test
    void topLinksReturnsMostClickedFirst() {
        UrlMapping quiet = service.shorten("https://www.example.com/quiet");
        UrlMapping popular = service.shorten("https://www.example.com/popular");
        service.resolve(popular.getCode());
        service.resolve(popular.getCode());
        service.resolve(quiet.getCode());

        List<UrlMapping> top = service.topLinks(10);

        assertThat(top).extracting(UrlMapping::getCode)
                .containsExactly(popular.getCode(), quiet.getCode());
    }

    @Test
    void topLinksRejectsOutOfRangeLimit() {
        assertThatThrownBy(() -> service.topLinks(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.topLinks(101))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void searchFindsByCodeSubstring() {
        service.shorten("https://www.example.com/alpha", "search-one");
        service.shorten("https://www.example.com/beta", "other-two");

        Page<UrlMapping> result = service.search("search", 0, 20);

        assertThat(result.getContent()).extracting(UrlMapping::getCode)
                .containsExactly("search-one");
    }

    @Test
    void searchFindsByUrlSubstringCaseInsensitive() {
        UrlMapping mapping = service.shorten("https://www.Example.com/Some/Path");

        Page<UrlMapping> result = service.search("EXAMPLE", 0, 20);

        assertThat(result.getContent()).extracting(UrlMapping::getCode)
                .containsExactly(mapping.getCode());
    }

    @Test
    void searchReturnsNewestFirst() {
        service.shorten("https://www.example.com/one", "find-first");
        service.shorten("https://www.example.com/two", "find-second");

        Page<UrlMapping> result = service.search("find", 0, 20);

        assertThat(result.getContent()).extracting(UrlMapping::getCode)
                .containsExactly("find-second", "find-first");
    }

    @Test
    void searchRejectsBlankQueryAndInvalidPagination() {
        assertThatThrownBy(() -> service.search("  ", 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search(null, 0, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("x", -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("x", 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void updateExpirySetsNewExpiry() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        UrlMapping updated = service.updateExpiry(mapping.getCode(), 30);

        assertThat(updated.getExpiresAt()).isNotNull();
        assertThat(updated.getExpiresAt()).isAfter(java.time.Instant.now());
    }

    @Test
    void updateExpiryClearsExpiryWhenNull() {
        UrlMapping mapping = service.shorten("https://www.example.com/", null,
                java.time.Instant.now().plusSeconds(3600));

        UrlMapping updated = service.updateExpiry(mapping.getCode(), null);

        assertThat(updated.getExpiresAt()).isNull();
    }

    @Test
    void updateExpiryRejectsNonPositiveDays() {
        UrlMapping mapping = service.shorten("https://www.example.com/");

        assertThatThrownBy(() -> service.updateExpiry(mapping.getCode(), 0))
                .isInstanceOf(InvalidUrlException.class);
        assertThatThrownBy(() -> service.updateExpiry(mapping.getCode(), -5))
                .isInstanceOf(InvalidUrlException.class);
    }

    @Test
    void updateExpiryThrowsForUnknownCode() {
        assertThatThrownBy(() -> service.updateExpiry("nope123", 30))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void deactivateStopsRedirects() {
        UrlMapping mapping = service.shorten("https://www.example.com/");
        service.resolve(mapping.getCode());

        UrlMapping deactivated = service.deactivate(mapping.getCode());

        assertThat(deactivated.getExpiresAt()).isNotNull();
        assertThatThrownBy(() -> service.resolve(mapping.getCode()))
                .isInstanceOf(UrlNotFoundException.class);
    }

    @Test
    void deactivateThrowsForUnknownCode() {
        assertThatThrownBy(() -> service.deactivate("nope123"))
                .isInstanceOf(UrlNotFoundException.class);
    }
}
