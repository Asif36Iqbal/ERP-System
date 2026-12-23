package com.erp.security;

import com.erp.common.ErpProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private static final String COOKIE = "erp_refresh";
    private final AuthService auth;
    private final ErpProperties props;

    public record LoginRequest(@NotBlank String username, @NotBlank @Size(max = 72) String password) {
    }

    public record PasswordChange(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }

    @PostMapping("/login")
    ResponseEntity<AuthService.Session> login(@Valid @RequestBody LoginRequest in) {
        var login = auth.login(in.username(), in.password());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(login.refreshToken(), Duration.ofDays(props.refreshTokenDays())))
                .body(login.session());
    }

    @PostMapping("/refresh")
    AuthService.Session refresh(@CookieValue(name = COOKIE, required = false) String token) {
        return auth.refresh(token);
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@CookieValue(name = COOKIE, required = false) String token) {
        auth.logout(token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePassword(@Valid @RequestBody PasswordChange in) {
        auth.changePassword(in.currentPassword(), in.newPassword());
    }

    private String cookie(String value, Duration age) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(props.secureCookies())
                .sameSite("Strict").path("/api/auth").maxAge(age).build().toString();
    }
}
