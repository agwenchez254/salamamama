package app.hms.patient.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BedRepository extends JpaRepository<Bed, UUID> {
    @Query("""
            select b from Bed b where b.wardId = :wardId and not exists
              (select 1 from Encounter e where e.bedId = b.id and e.status in ('ARRIVED','TRIAGED','IN_PROGRESS'))
            order by b.label
            """)
    List<Bed> findFree(@Param("wardId") UUID wardId);
}
