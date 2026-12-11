package com.paramjogi.urlshortener;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UrlMappingRepository extends JpaRepository<UrlMapping, Long> {

    Optional<UrlMapping> findByCode(String code);

    boolean existsByCode(String code);

    /** Newest links first; id breaks ties when two links share a createdAt. */
    Page<UrlMapping> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    /** Most-clicked links first; id breaks ties when two links share a click count. */
    Page<UrlMapping> findAllByOrderByClickCountDescIdDesc(Pageable pageable);

    /** Links whose code or original URL contains the query (case-insensitive), newest first. */
    Page<UrlMapping> findByCodeContainingIgnoreCaseOrOriginalUrlContainingIgnoreCaseOrderByCreatedAtDescIdDesc(
            String code, String originalUrl, Pageable pageable);

    /** Removes links that expired before the given time; returns how many were removed. */
    long deleteByExpiresAtBefore(Instant instant);
}
