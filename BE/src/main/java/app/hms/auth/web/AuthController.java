package app.hms.auth.web;

import app.hms.auth.internal.AuthService;
import app.hms.shared.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    record RefreshRequest(@NotBlank String refreshToken) {}

    private final AuthService auth;

    AuthController(AuthService auth) { this.auth = auth; }

    @PostMapping("/login")
    AuthService.Tokens login(@Valid @RequestBody LoginRequest r) { return auth.login(r.username(), r.password()); }

    @PostMapping("/refresh")
    AuthService.Tokens refresh(@Valid @RequestBody RefreshRequest r) { return auth.refresh(r.refreshToken()); }

    @PostMapping("/logout")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshRequest r) { auth.logout(r.refreshToken()); }

    /** Doctors, midwives and nurses of the caller's facility; used to book appointments. */
    @GetMapping("/practitioners")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
    java.util.List<AuthService.Practitioner> practitioners() { return auth.practitioners(CurrentUser.require().facilityId()); }

    @GetMapping("/me")
    AuthService.UserView me() { return auth.me(CurrentUser.require().id()); }
}
