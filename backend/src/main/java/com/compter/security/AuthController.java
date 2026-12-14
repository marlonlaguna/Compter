package com.compter.security;

import com.compter.common.Audit;
import com.compter.tenancy.TenantRegistry.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.compter.security.TenantAuthenticationFilter.TENANT_ATTRIBUTE;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record Login(@NotBlank @Email @Size(max=254) String email,
                        @NotBlank @Size(max=72) String password) {}
    public record Activate(@NotBlank @Size(max=100) String token,
                           @NotBlank @Size(min=12, max=72) String password) {}
    public record LoginResult(String accessToken, String tokenType, Instant expiresAt, CurrentUser user) {}
    private final Passwords passwords;
    public AuthController(Passwords passwords) { this.passwords = passwords; }

    @PostMapping("/login")
    public LoginResult login(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t, @Valid @RequestBody Login body) {
        LoginResult result = t.transactions().execute(status -> {
            var rows = t.jdbc().queryForList("SELECT * FROM app_user WHERE email = ? FOR UPDATE",
                    body.email().trim().toLowerCase(Locale.ROOT));
            if (rows.isEmpty()) { passwords.matches(body.password(), null); return null; }
            var row = rows.getFirst();
            Timestamp locked = (Timestamp) row.get("locked_until");
            if (locked != null && locked.toInstant().isAfter(Instant.now())) return null;
            if (locked != null) t.jdbc().update("UPDATE app_user SET failed_attempts = 0, locked_until = NULL WHERE id = ?", row.get("id"));
            boolean valid = passwords.matches(body.password(), (String) row.get("password_hash"));
            UUID userId = (UUID) row.get("id");
            if (!valid || !Boolean.TRUE.equals(row.get("active"))) {
                t.jdbc().update("""
                        UPDATE app_user SET failed_attempts = failed_attempts + 1,
                        locked_until = CASE WHEN failed_attempts + 1 >= 5
                            THEN CURRENT_TIMESTAMP + INTERVAL '15 minutes' ELSE NULL END
                        WHERE id = ?
                        """, userId);
                return null;
            }
            t.jdbc().update("UPDATE app_user SET failed_attempts = 0, locked_until = NULL WHERE id = ?", userId);
            t.jdbc().update("DELETE FROM auth_session WHERE expires_at <= CURRENT_TIMESTAMP");
            String token = Tokens.create();
            Instant expires = Instant.now().plus(8, ChronoUnit.HOURS);
            t.jdbc().update("INSERT INTO auth_session(token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                    Tokens.hash(token), userId, Timestamp.from(expires));
            Audit.record(t, userId, "LOGIN", userId);
            return new LoginResult(token, "Bearer", expires,
                    new CurrentUser(userId, (String) row.get("email"), (String) row.get("role")));
        });
        if (result == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales no válidas");
        return result;
    }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activate(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t, @Valid @RequestBody Activate body) {
        String hash = passwords.encode(body.password());
        Boolean activated = t.transactions().execute(status -> {
            var users = t.jdbc().queryForList("""
                    SELECT user_id FROM invitation WHERE token_hash = ?
                    AND used_at IS NULL AND expires_at > CURRENT_TIMESTAMP FOR UPDATE
                    """, Tokens.hash(body.token()));
            if (users.isEmpty()) return false;
            UUID id = (UUID) users.getFirst().get("user_id");
            int updated = t.jdbc().update("""
                    UPDATE app_user SET password_hash = ?, active = true, failed_attempts = 0, locked_until = NULL
                    WHERE id = ? AND NOT active AND role = 'CLIENTE'
                    """, hash, id);
            if (updated != 1) return false;
            t.jdbc().update("UPDATE invitation SET used_at = CURRENT_TIMESTAMP WHERE user_id = ? AND used_at IS NULL", id);
            Audit.record(t, id, "ACCOUNT_ACTIVATED", id);
            return true;
        });
        if (!Boolean.TRUE.equals(activated)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La invitación no es válida o ha vencido");
    }

    @GetMapping("/me")
    public CurrentUser me(@AuthenticationPrincipal CurrentUser user) { return user; }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t,
            @RequestHeader("Authorization") String bearer, @AuthenticationPrincipal CurrentUser user) {
        t.transactions().executeWithoutResult(status -> {
            t.jdbc().update("DELETE FROM auth_session WHERE token_hash = ?", Tokens.hash(bearer.substring(7)));
            Audit.record(t, user.id(), "LOGOUT", user.id());
        });
    }
}
