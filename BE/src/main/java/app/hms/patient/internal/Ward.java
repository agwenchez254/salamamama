package app.hms.patient.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "ward")
@Getter
@Setter
public class Ward {
    @Id private UUID id;
    private UUID facilityId;
    private String code;
    private String name;
    private String type;
}
