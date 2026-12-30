package app.hms.patient.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, UUID> {
    Optional<Patient> findByNationalIdHash(String hash);

    @Query(value = "select 'MRN' || nextval('mrn_seq')", nativeQuery = true)
    String nextMrn();

    @Query("""
            select p from Patient p
            where p.facilityId = :facilityId
              and (lower(p.familyName) like lower(concat(:q, '%')) or lower(p.givenName) like lower(concat(:q, '%'))
                   or upper(p.mrn) = upper(:q))
            """)
    Page<Patient> search(@Param("facilityId") UUID facilityId, @Param("q") String q, Pageable pageable);
}
