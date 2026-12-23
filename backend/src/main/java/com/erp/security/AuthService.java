package com.erp.security;

import com.erp.admin.*;
import com.erp.common.BusinessException;
import com.erp.common.ErpProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AuthService {
    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(15);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwt;
    private final JdbcClient jdbc;
    private final ErpProperties props;
    private final AuditService audit;
    private final SecureRandom random = new SecureRandom();

    public record Me(Long id, String username, String fullName, Set<Permission> permissions) {
        static Me of(AppUser u) {
            return new Me(u.getId(), u.getUsername(), u.getFullName(), u.permissions());
        }
    }

    public record Session(String accessToken, Me user) {
    }

    public record Login(Session session, String refreshToken) {
    }

    // A failed login must still save the failure counter.
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public Login login(String username, String password) {
        AppUser user = users.findForLogin(username.trim().toLowerCase()).orElse(null);
        if (user == null) {
            encoder.encode(password); // same work as a real check, so response time does not reveal user names
            throw new BadCredentialsException("Wrong user name or password");
        }
        Instant now = Instant.now();
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new BadCredentialsException("Too many failed attempts. Try again in a few minutes.");
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.setFailedAttempts(user.getFailedAttempts() + 1);
            if (user.getFailedAttempts() >= MAX_FAILURES) {
                user.setLockedUntil(now.plus(LOCK_TIME));
                user.setFailedAttempts(0);
                audit.logAs(user.getUsername(), "LOCKED", "User", user.getUsername(), "Too many failed logins");
            }
            throw new BadCredentialsException("Wrong user name or password");
        }
        if (!user.isEnabled()) throw new BadCredentialsException("This account is disabled");
        user.setFailedAttempts(0);
        user.setLockedUntil(null);

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("delete from refresh_token where expires_at < now()").update();
        jdbc.sql("insert into refresh_token (token_hash, user_id, expires_at) values (?, ?, ?)")
                .params(hash(refresh), user.getId(), Timestamp.from(now.plus(Duration.ofDays(props.refreshTokenDays()))))
                .update();
        audit.logAs(user.getUsername(), "LOGIN", "User", user.getUsername(), null);
        return new Login(session(user), refresh);
    }

    /** Issues a new access token. Permission changes and disabled accounts take effect here. */
    @Transactional(readOnly = true)
    public Session refresh(String refreshToken) {
        return jdbc.sql("select user_id from refresh_token where token_hash = ? and expires_at > now()")
                .param(hash(refreshToken == null ? "" : refreshToken)).query(Long.class).optional()
                .flatMap(users::findById).filter(AppUser::isEnabled)
                .map(this::session)
                .orElseThrow(() -> new BadCredentialsException("Please sign in"));
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken != null) {
            jdbc.sql("delete from refresh_token where token_hash = ?").param(hash(refreshToken)).update();
        }
    }

    @Transactional
    public void changePassword(String current, String next) {
        AppUser user = users.findByUsername(CurrentUser.name()).orElseThrow();
        BusinessException.check(encoder.matches(current, user.getPasswordHash()), "The current password is wrong");
        user.setPasswordHash(encoder.encode(next));
        jdbc.sql("delete from refresh_token where user_id = ?").param(user.getId()).update();
        audit.log("PASSWORD", "User", user.getUsername(), null);
    }

    private Session session(AppUser user) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(user.getUsername())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofMinutes(props.accessTokenMinutes())))
                .claim("permissions", user.permissions().stream().map(Enum::name).toList())
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new Session(jwt.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), Me.of(user));
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
