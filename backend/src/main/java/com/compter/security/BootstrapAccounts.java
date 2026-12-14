package com.compter.security;

import com.compter.tenancy.TenantRegistry;
import com.compter.common.Audit;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class BootstrapAccounts implements ApplicationRunner {
    private final TenantRegistry registry;
    private final Passwords passwords;
    private final boolean enabled;
    private final String email;
    private final String password;
    public BootstrapAccounts(TenantRegistry registry, Passwords passwords,
            @Value("${compter.bootstrap.enabled:false}") boolean enabled,
            @Value("${compter.bootstrap.email:}") String email,
            @Value("${compter.bootstrap.password:}") String password) {
        this.registry = registry; this.passwords = passwords; this.enabled = enabled;
        this.email = email.trim().toLowerCase(Locale.ROOT); this.password = password;
    }
    @Override public void run(ApplicationArguments args) {
        if (!enabled) return;
        if (!email.matches("[^@ ]+@[^@ ]+[.][^@ ]+") || email.length() > 254) {
            throw new IllegalArgumentException("Configura BOOTSTRAP_EMAIL válido");
        }
        String hash = passwords.encode(password);
        // Explicit first-run provisioning only; never changes an existing password or role.
        registry.all().values().forEach(t -> t.transactions().executeWithoutResult(status -> {
            UUID id = UUID.randomUUID();
            int inserted = t.jdbc().update("""
                    INSERT INTO app_user(id, email, password_hash, role, active)
                    VALUES (?, ?, ?, 'CONTADOR', true) ON CONFLICT (email) DO NOTHING
                    """, id, email, hash);
            if (inserted == 1) Audit.record(t, null, "ACCOUNTANT_BOOTSTRAPPED", id);
        }));
    }
}
