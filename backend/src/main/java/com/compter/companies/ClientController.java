package com.compter.companies;

import com.compter.common.Audit;
import com.compter.security.CurrentUser;
import com.compter.security.Tokens;
import com.compter.tenancy.TenantRegistry.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.compter.security.TenantAuthenticationFilter.TENANT_ATTRIBUTE;

@RestController
@RequestMapping("/api/clients")
public class ClientController {
    public record NewClient(@NotBlank @Email @Size(max=254) String email) {}
    public record Client(UUID id, String email, boolean active) {}
    public record Invitation(UUID clientId, String email, String invitationToken, Instant expiresAt) {}

    @GetMapping
    public List<Client> list(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t) {
        return t.jdbc().query("SELECT id, email, active FROM app_user WHERE role = 'CLIENTE' ORDER BY email",
                (rs, n) -> new Client(rs.getObject("id", UUID.class), rs.getString("email"), rs.getBoolean("active")));
    }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Invitation invite(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody NewClient body) {
        return t.transactions().execute(status -> {
            String email = body.email().trim().toLowerCase(Locale.ROOT);
            UUID newId = UUID.randomUUID();
            t.jdbc().update("INSERT INTO app_user(id, email, role) VALUES (?, ?, 'CLIENTE') ON CONFLICT (email) DO NOTHING", newId, email);
            var existing = t.jdbc().queryForMap("SELECT id, active, role FROM app_user WHERE email = ? FOR UPDATE", email);
            if (Boolean.TRUE.equals(existing.get("active")) || !existing.get("role").equals("CLIENTE")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "El usuario ya está activo o no es cliente");
            }
            UUID id = (UUID) existing.get("id");
            t.jdbc().update("DELETE FROM invitation WHERE user_id = ? AND used_at IS NULL", id);
            String token = Tokens.create();
            Instant expires = Instant.now().plus(48, ChronoUnit.HOURS);
            t.jdbc().update("INSERT INTO invitation(token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                    Tokens.hash(token), id, Timestamp.from(expires));
            Audit.record(t, user.id(), "CLIENT_INVITED", id);
            return new Invitation(id, email, token, expires);
        });
    }
}
