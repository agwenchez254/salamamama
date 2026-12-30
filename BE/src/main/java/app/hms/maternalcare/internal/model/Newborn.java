package app.hms.maternalcare.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "newborn")
@Getter
@Setter
public class Newborn {
    @Id private UUID id;
    private UUID deliveryId;
    private UUID patientId;
    private String sex;
    @Column(name = "apgar_1") private Short apgar1;
    @Column(name = "apgar_5") private Short apgar5;
    @Column(name = "birth_weight_g") private Integer birthWeightG;
    private Short gestationalWeeks;
    private boolean nicuHandoff;
    private String nicuReason;
    private String birthRegistrationNo;
    private LocalDate birthRegisteredAt;
}
