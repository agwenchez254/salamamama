package app.hms.maternalcare.internal.domain;

import app.hms.shared.coding.CodeableConcept;
import java.time.LocalDate;
import java.util.List;

/**
 * Starter immunization schedule for a newborn (Kenya KEPI-style). Vaccine codes are LOCAL placeholders:
 * TODO map to CVX/SNOMED CT and confirm the current national schedule before production.
 */
public final class NewbornImmunizations {
    public record Dose(CodeableConcept vaccine, int dose, LocalDate due) {}
    private NewbornImmunizations() {}

    public static List<Dose> starter(LocalDate birth) {
        return List.of(
                new Dose(CodeableConcept.local("BCG", "BCG vaccine"), 1, birth),
                new Dose(CodeableConcept.local("OPV", "Oral polio vaccine"), 0, birth),
                new Dose(CodeableConcept.local("OPV", "Oral polio vaccine"), 1, birth.plusWeeks(6)),
                new Dose(CodeableConcept.local("PENTA", "Pentavalent (DPT-HepB-Hib)"), 1, birth.plusWeeks(6)),
                new Dose(CodeableConcept.local("PCV10", "Pneumococcal conjugate"), 1, birth.plusWeeks(6)),
                new Dose(CodeableConcept.local("ROTA", "Rotavirus"), 1, birth.plusWeeks(6)),
                new Dose(CodeableConcept.local("OPV", "Oral polio vaccine"), 2, birth.plusWeeks(10)),
                new Dose(CodeableConcept.local("PENTA", "Pentavalent (DPT-HepB-Hib)"), 2, birth.plusWeeks(10)),
                new Dose(CodeableConcept.local("PCV10", "Pneumococcal conjugate"), 2, birth.plusWeeks(10)),
                new Dose(CodeableConcept.local("ROTA", "Rotavirus"), 2, birth.plusWeeks(10)),
                new Dose(CodeableConcept.local("OPV", "Oral polio vaccine"), 3, birth.plusWeeks(14)),
                new Dose(CodeableConcept.local("PENTA", "Pentavalent (DPT-HepB-Hib)"), 3, birth.plusWeeks(14)),
                new Dose(CodeableConcept.local("PCV10", "Pneumococcal conjugate"), 3, birth.plusWeeks(14)),
                new Dose(CodeableConcept.local("MR", "Measles-rubella"), 1, birth.plusMonths(9)));
    }
}
