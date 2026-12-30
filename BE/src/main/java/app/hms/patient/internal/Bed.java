package app.hms.patient.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "bed")
@Getter
@Setter
public class Bed {
    @Id private UUID id;
    private UUID wardId;
    private String label;
}
