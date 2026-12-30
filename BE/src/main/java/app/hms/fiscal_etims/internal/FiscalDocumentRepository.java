package app.hms.fiscal_etims.internal;

import app.hms.fiscal_etims.FiscalStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface FiscalDocumentRepository extends JpaRepository<FiscalDocument, UUID> {
    Optional<FiscalDocument> findByIdempotencyKey(String key);
    List<FiscalDocument> findByReferenceId(UUID referenceId);
    Page<FiscalDocument> findByFacilityIdAndStatusIn(UUID facilityId, Collection<FiscalStatus> statuses, Pageable pageable);

    @Query("""
            select f.id from FiscalDocument f
            where f.status in (app.hms.fiscal_etims.FiscalStatus.PENDING_FISCALIZATION, app.hms.fiscal_etims.FiscalStatus.FAILED_RETRYABLE)
              and f.nextAttemptAt <= :now order by f.nextAttemptAt
            """)
    List<UUID> findDueIds(@Param("now") Instant now, Pageable limit);

    /** Row lock with SKIP LOCKED so parallel nodes never submit the same document twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select f from FiscalDocument f where f.id = :id")
    Optional<FiscalDocument> lockById(@Param("id") UUID id);
}
