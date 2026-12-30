package app.hms.appointment.internal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DutyOffRepository extends JpaRepository<DutyOff, UUID> {
    boolean existsByUserIdAndOffDate(UUID userId, LocalDate offDate);

    boolean existsByFacilityIdAndUserIdAndOffDate(UUID facilityId, UUID userId, LocalDate offDate);

    List<DutyOff> findByFacilityIdAndOffDate(UUID facilityId, LocalDate offDate);

    @Query("""
            select o from DutyOff o
            where o.facilityId = :facilityId and o.offDate >= :from and o.offDate <= :to
              and (:userId is null or o.userId = :userId)
            order by o.offDate
            """)
    List<DutyOff> find(@Param("facilityId") UUID facilityId, @Param("userId") UUID userId,
                       @Param("from") LocalDate from, @Param("to") LocalDate to);
}
