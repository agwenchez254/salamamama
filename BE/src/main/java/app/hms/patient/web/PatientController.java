package app.hms.patient.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.patient.AccessScope;
import app.hms.patient.internal.Patient;
import app.hms.patient.internal.PatientConsent;
import app.hms.patient.internal.PatientService;
import app.hms.shared.security.PatientScoped;
import app.hms.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping("/api/v1/patients")
class PatientController {
    record PatientRequest(@NotBlank @Size(max = 100) String givenName, @NotBlank @Size(max = 100) String familyName,
                          @NotNull @Past LocalDate birthDate,
                          @NotNull @Pattern(regexp = "female|male|other|unknown", message = "must be female, male, other or unknown") String sex,
                          @Size(max = 30) String phone, @Size(max = 30) String nationalId, @Size(max = 300) String address) {
        PatientService.RegisterCommand toCommand() {
            return new PatientService.RegisterCommand(givenName, familyName, birthDate, sex, phone, nationalId, address);
        }
    }
    record PatientView(UUID id, String mrn, String givenName, String familyName, LocalDate birthDate, String sex, String phone,
                       String nationalId, String address, UUID facilityId, UUID motherPatientId, long version) implements PatientScoped {
        public UUID patientId() { return id; }
        static PatientView of(Patient p) {
            return new PatientView(p.getId(), p.getMrn(), p.getGivenName(), p.getFamilyName(), p.getBirthDate(), p.getSex(),
                    p.getPhone(), mask(p.getNationalId()), p.getAddress(), p.getFacilityId(), p.getMotherPatientId(), p.getVersion());
        }
        private static String mask(String s) { return s == null || s.length() < 4 ? s : "****" + s.substring(s.length() - 3); }
    }
    record PatientListItem(UUID id, String mrn, String givenName, String familyName, LocalDate birthDate, String sex) {}
    record RectifyRequest(@Valid PatientRequest patient, @NotBlank @Size(min = 5, max = 500) String reason) {}
    record ConsentRequest(@NotBlank String purpose, @NotBlank String lawfulBasis, String recipient, boolean granted) {}
    record ConsentView(UUID id, String purpose, String lawfulBasis, String recipient, boolean granted, Instant grantedAt) {
        static ConsentView of(PatientConsent c) { return new ConsentView(c.getId(), c.getPurpose(), c.getLawfulBasis(), c.getRecipient(), c.isGranted(), c.getGrantedAt()); }
    }

    private final PatientService service;

    PatientController(PatientService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "CREATE", resource = "Patient")
    PatientView register(@Valid @RequestBody PatientRequest r) { return PatientView.of(service.register(r.toCommand())); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST','BILLING','OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')")
    @Audited(action = "READ", resource = "Patient")
    PatientView get(@PathVariable UUID id) { return PatientView.of(service.get(id, AccessScope.DEMOGRAPHIC)); }

    @GetMapping
    @PreAuthorize("hasAnyRole('RECEPTIONIST','BILLING','OB_GYN','MIDWIFE','NURSE')")
    PageResponse<PatientListItem> search(@RequestParam @Size(min = 2, max = 60) String q,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("familyName", "givenName"));
        return PageResponse.of(service.search(q, pageable),
                p -> new PatientListItem(p.getId(), p.getMrn(), p.getGivenName(), p.getFamilyName(), p.getBirthDate(), p.getSex()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
    PatientView rectify(@PathVariable UUID id, @Valid @RequestBody RectifyRequest r) {
        return PatientView.of(service.rectify(id, r.patient().toCommand(), r.reason()));
    }

    @PostMapping("/{id}/consents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "CONSENT", resource = "Patient")
    ConsentView consent(@PathVariable UUID id, @Valid @RequestBody ConsentRequest r) {
        return ConsentView.of(service.recordConsent(id, r.purpose(), r.lawfulBasis(), r.recipient(), r.granted()));
    }

    @GetMapping("/{id}/consents")
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')")
    List<ConsentView> consents(@PathVariable UUID id) { return service.consentsOf(id).stream().map(ConsentView::of).toList(); }
}
