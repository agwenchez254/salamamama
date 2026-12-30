package app.hms.maternalcare.web;

import app.hms.maternalcare.internal.domain.RiskFlag;
import app.hms.maternalcare.internal.model.AncVisit;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.Delivery;
import app.hms.maternalcare.internal.model.EpdsScreening;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.ImmunizationRecord;
import app.hms.maternalcare.internal.model.Newborn;
import app.hms.maternalcare.internal.model.PostpartumVisit;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.maternalcare.internal.model.Referral;
import app.hms.shared.coding.CodeableConcept;
import app.hms.shared.security.PatientScoped;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Request/response shapes for the maternal care API. Entities never cross the HTTP boundary. */
final class MaternalDtos {
    private MaternalDtos() {}

    // ---- episodes / ANC ----
    record OpenEpisodeRequest(@NotNull UUID patientId, LocalDate lmp, LocalDate ultrasoundEdd, @Min(1) @Max(20) int gravida,
                              @Min(0) @Max(20) int parity, @Min(0) @Max(20) int abortions, Set<RiskFlag> riskFlags) implements PatientScoped {}
    record EpisodeView(UUID id, UUID patientId, LocalDate lmp, LocalDate edd, String eddMethod, int gravida, int parity, int abortions,
                       String status, Set<RiskFlag> riskFlags, int gestationalDays, long version) implements PatientScoped {
        static EpisodeView of(PregnancyEpisode e, int ga) {
            return new EpisodeView(e.getId(), e.getPatientId(), e.getLmp(), e.getEdd(), e.getEddMethod().name(), e.getGravida(), e.getParity(),
                    e.getAbortions(), e.getStatus().name(), Set.copyOf(e.getRiskFlags()), ga, e.getVersion());
        }
    }
    record AncVisitView(UUID id, short visitNumber, LocalDate scheduledDate, Instant performedAt, String status, Integer gestationalDays,
                        BigDecimal fundalHeightCm, Short fetalHeartRate, String fetalMovement, String presentation, String notes) {
        static AncVisitView of(AncVisit v) {
            return new AncVisitView(v.getId(), v.getVisitNumber(), v.getScheduledDate(), v.getPerformedAt(), v.getStatus().name(), v.getGestationalDays(),
                    v.getFundalHeightCm(), v.getFetalHeartRate(), v.getFetalMovement(), v.getPresentation(), v.getNotes());
        }
    }
    record CompleteAncRequest(@DecimalMin("0.0") @DecimalMax("60.0") BigDecimal fundalHeightCm, @Min(0) @Max(300) Short fetalHeartRate,
                              @Pattern(regexp = "NORMAL|REDUCED|ABSENT|NOT_YET_FELT") String fetalMovement,
                              @Pattern(regexp = "CEPHALIC|BREECH|TRANSVERSE|NOT_ASSESSED") String presentation,
                              @Size(max = 2000) String notes, @Min(40) @Max(300) Integer systolic, @Min(20) @Max(200) Integer diastolic) {}
    record RiskFlagRequest(@NotNull RiskFlag flag) {}

    // ---- observations ----
    record ObservationRequest(UUID episodeId, UUID encounterId, @NotBlank String category, @NotNull @Valid CodeInput code, BigDecimal value,
                              @Size(max = 30) String unit, @Size(max = 500) String text, Instant effectiveAt,
                              ClinicalObservation.Source source, @Size(max = 120) String sourceDetail) {}
    record CodeInput(@NotBlank String system, String version, @NotBlank String code, String display) {
        CodeableConcept toConcept() { return new CodeableConcept(system, version, code, display); }
    }
    record BloodPressureRequest(UUID episodeId, UUID encounterId, @Min(40) @Max(300) int systolic, @Min(20) @Max(200) int diastolic, Instant effectiveAt,
                                ClinicalObservation.Source source, @Size(max = 120) String sourceDetail) {}
    record CorrectionRequest(BigDecimal value, @Size(max = 500) String text, @NotBlank @Size(min = 5, max = 500) String reason) {}
    record ObservationView(UUID id, UUID patientId, UUID episodeId, String category, CodeableConcept code, BigDecimal value, String unit, String text,
                           Instant effectiveAt, Instant issuedAt, boolean lateArrival, String status, UUID supersedesId, String correctionReason,
                           String source, String sourceDetail, UUID recordedBy) implements PatientScoped {
        static ObservationView of(ClinicalObservation o) {
            return new ObservationView(o.getId(), o.getPatientId(), o.getEpisodeId(), o.getCategory(), o.getCode(), o.getValueNumeric(), o.getValueUnit(),
                    o.getValueText(), o.getEffectiveAt(), o.getIssuedAt(), o.isLateArrival(), o.getStatus().name(), o.getSupersedesId(),
                    o.getCorrectionReason(), o.getSource().name(), o.getSourceDetail(), o.getRecordedBy());
        }
    }
    record RecordedView(List<ObservationView> observations, List<EscalationView> escalations) {}

    // ---- escalations / referrals ----
    record SymptomRequest(@NotNull UUID patientId, UUID episodeId, @NotEmpty List<@Pattern(regexp = "SEVERE_HEADACHE|VISUAL_DISTURBANCE|EPIGASTRIC_PAIN|HEAVY_BLEEDING|REDUCED_FETAL_MOVEMENT|CONVULSION|FEVER|ABDOMINAL_PAIN|SHORTNESS_OF_BREATH|LEAKING_FLUID|SUICIDAL_THOUGHTS|UNCONSCIOUS|SWOLLEN_FACE_HANDS") String> symptoms,
                          @Size(max = 500) String notes) implements PatientScoped {}
    record ResolveRequest(@Size(max = 1000) String note) {}
    record EscalationView(UUID id, UUID patientId, UUID episodeId, String sourceType, UUID sourceId, String severity, String reason, String status,
                          UUID assignedTo, Instant raisedAt, Instant acknowledgedAt, Instant resolvedAt, String resolutionNote, long version) implements PatientScoped {
        static EscalationView of(Escalation e) {
            return new EscalationView(e.getId(), e.getPatientId(), e.getEpisodeId(), e.getSourceType().name(), e.getSourceId(), e.getSeverity().name(), e.getReason(),
                    e.getStatus().name(), e.getAssignedTo(), e.getRaisedAt(), e.getAcknowledgedAt(), e.getResolvedAt(), e.getResolutionNote(), e.getVersion());
        }
    }
    record ReferralRequest(@NotNull UUID patientId, UUID episodeId, UUID escalationId, @NotNull Referral.Type type, @Size(max = 200) String destination,
                           @Size(max = 1000) String notes) implements PatientScoped {}
    record ReferralStatusRequest(@NotNull Referral.Status status, Instant scheduledFor) {}
    record ReferralView(UUID id, UUID patientId, UUID episodeId, UUID escalationId, String type, String status, String destination,
                        Instant requestedAt, Instant scheduledFor, Instant attendedAt) implements PatientScoped {
        static ReferralView of(Referral r) {
            return new ReferralView(r.getId(), r.getPatientId(), r.getEpisodeId(), r.getEscalationId(), r.getType().name(), r.getStatus().name(),
                    r.getDestination(), r.getRequestedAt(), r.getScheduledFor(), r.getAttendedAt());
        }
    }

    // ---- EPDS ----
    record EpdsRequest(@NotNull @Size(min = 10, max = 10, message = "EPDS needs exactly 10 answers") List<@Min(0) @Max(3) Short> answers) {
        short[] toArray() { short[] a = new short[answers.size()]; for (int i = 0; i < a.length; i++) a[i] = answers.get(i); return a; }
    }
    record EpdsView(UUID id, UUID patientId, String phase, Instant administeredAt, int totalScore, boolean selfHarmFlag, String riskLevel,
                    UUID escalationId, EscalationView escalation, ReferralView referral) implements PatientScoped {
        static EpdsView of(EpdsScreening s, Escalation e, Referral r) {
            return new EpdsView(s.getId(), s.getPatientId(), s.getPhase().name(), s.getAdministeredAt(), s.getTotalScore(), s.isSelfHarmFlag(),
                    s.getRiskLevel().name(), s.getEscalationId(), e == null ? null : EscalationView.of(e), r == null ? null : ReferralView.of(r));
        }
    }

    // ---- delivery / postpartum ----
    record NewbornRequest(@NotBlank @Pattern(regexp = "female|male|unknown") String sex, @Min(0) @Max(10) Short apgar1, @Min(0) @Max(10) Short apgar5,
                          @Min(200) @Max(7000) Integer birthWeightG, @Min(20) @Max(45) Short gestationalWeeks, boolean nicuHandoff,
                          @Size(max = 300) String nicuReason, @Size(max = 40) String birthRegistrationNo) {}
    record DeliveryRequest(@NotNull Instant deliveredAt, @NotBlank @Pattern(regexp = "SVD|ASSISTED_VAGINAL|CS_ELECTIVE|CS_EMERGENCY") String mode,
                           @NotBlank @Pattern(regexp = "LIVE_BIRTH|STILLBIRTH") String outcome, @Min(0) @Max(10000) Integer bloodLossMl,
                           @Size(max = 2000) String complications, @Valid List<NewbornRequest> newborns) {}
    record NewbornView(UUID id, UUID patientId, String sex, Short apgar1, Short apgar5, Integer birthWeightG, boolean nicuHandoff, String birthRegistrationNo) {
        static NewbornView of(Newborn n) {
            return new NewbornView(n.getId(), n.getPatientId(), n.getSex(), n.getApgar1(), n.getApgar5(), n.getBirthWeightG(), n.isNicuHandoff(), n.getBirthRegistrationNo());
        }
    }
    record PostpartumVisitView(UUID id, String type, Instant dueAt, Instant windowEnd, String status, Instant completedAt, Short systolic, Short diastolic,
                               String lochia, String woundStatus, String lactationNotes, Boolean contraceptionCounselled, String contraceptionMethod,
                               String notes, boolean late) {
        static PostpartumVisitView of(PostpartumVisit v) {
            return new PostpartumVisitView(v.getId(), v.getType().name(), v.getDueAt(), v.getWindowEnd(), v.getStatus().name(), v.getCompletedAt(),
                    v.getSystolic(), v.getDiastolic(), v.getLochia(), v.getWoundStatus(), v.getLactationNotes(), v.getContraceptionCounselled(),
                    v.getContraceptionMethod(), v.getNotes(), v.getCompletedAt() != null && v.getCompletedAt().isAfter(v.getWindowEnd()));
        }
    }
    record DeliveryView(UUID id, UUID episodeId, UUID patientId, Instant deliveredAt, String mode, String outcome, Integer bloodLossMl,
                        List<NewbornView> newborns, List<PostpartumVisitView> postpartumVisits) implements PatientScoped {
        static DeliveryView of(Delivery d, List<Newborn> n, List<PostpartumVisit> v) {
            return new DeliveryView(d.getId(), d.getEpisodeId(), d.getPatientId(), d.getDeliveredAt(), d.getMode(), d.getOutcome(), d.getBloodLossMl(),
                    n.stream().map(NewbornView::of).toList(), v.stream().map(PostpartumVisitView::of).toList());
        }
    }
    record CompletePostpartumRequest(@Min(40) @Max(300) Integer systolic, @Min(20) @Max(200) Integer diastolic,
                                     @Pattern(regexp = "NORMAL|HEAVY|FOUL_SMELLING|ABSENT") String lochia,
                                     @Pattern(regexp = "HEALING|INFECTED|DEHISCED|NOT_APPLICABLE") String woundStatus,
                                     @Size(max = 2000) String lactationNotes, Boolean contraceptionCounselled, @Size(max = 60) String contraceptionMethod,
                                     @Size(max = 2000) String notes) {}

    // ---- immunization ----
    record AdministerRequest(@Size(max = 40) String lotNumber) {}
    record ImmunizationView(UUID id, CodeableConcept vaccine, int doseNumber, LocalDate dueDate, String status, boolean overdue, Instant administeredAt, String origin) {
        static ImmunizationView of(ImmunizationRecord i, boolean overdue) {
            return new ImmunizationView(i.getId(), i.getVaccine(), i.getDoseNumber(), i.getDueDate(), i.getStatus().name(), overdue, i.getAdministeredAt(), i.getOrigin());
        }
    }
}
