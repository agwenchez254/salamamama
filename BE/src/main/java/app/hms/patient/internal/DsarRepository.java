package app.hms.patient.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DsarRepository extends JpaRepository<DsarRequest, UUID> {
    List<DsarRequest> findByStatusOrderByDueAtAsc(String status);
}
