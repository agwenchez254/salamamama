package app.hms.audit.internal;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    @Query("""
            select a from AuditEvent a
            where (:patientId is null or a.patientId = :patientId)
              and (:actorId is null or a.actorId = :actorId)
              and (:breakGlassOnly = false or a.breakGlass = true)
              and a.occurredAt >= :from and a.occurredAt < :to
            """)
    Page<AuditEvent> search(@Param("patientId") UUID patientId, @Param("actorId") UUID actorId,
                            @Param("breakGlassOnly") boolean breakGlassOnly,
                            @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);
}
