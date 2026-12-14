package com.compter.companies;

import com.compter.common.Audit;
import com.compter.security.CurrentUser;
import com.compter.tenancy.TenantRegistry.Tenant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.compter.security.TenantAuthenticationFilter.TENANT_ATTRIBUTE;

@RestController
@RequestMapping("/api/companies")
public class CompanyController {
    public record NewCompany(@NotBlank @Size(max=200) String name,
                             @NotBlank @Pattern(regexp="[0-9]{14}") String rtn) {}
    public record Company(UUID id, String name, String rtn, String currency) {}
    private static final RowMapper<Company> MAPPER = (rs, n) -> new Company(
            rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("rtn"), rs.getString("currency"));

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Company create(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t,
            @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody NewCompany body) {
        return t.transactions().execute(status -> {
            UUID id = UUID.randomUUID();
            t.jdbc().update("INSERT INTO company(id, name, rtn, created_by) VALUES (?, ?, ?, ?)",
                    id, body.name().trim(), body.rtn(), user.id());
            Audit.record(t, user.id(), "COMPANY_CREATED", id);
            return new Company(id, body.name().trim(), body.rtn(), "HNL");
        });
    }
    @GetMapping
    public List<Company> list(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t,
            @AuthenticationPrincipal CurrentUser user) {
        if (user.role().equals("CONTADOR")) return t.jdbc().query("SELECT * FROM company ORDER BY name, id", MAPPER);
        return t.jdbc().query("""
                SELECT c.* FROM company c JOIN company_client a ON a.company_id = c.id
                WHERE a.client_id = ? ORDER BY c.name, c.id
                """, MAPPER, user.id());
    }
    @GetMapping("/{id}")
    public Company get(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t,
            @AuthenticationPrincipal CurrentUser user, @PathVariable UUID id) {
        var rows = t.jdbc().query("""
                SELECT c.* FROM company c WHERE c.id = ? AND
                (? = 'CONTADOR' OR EXISTS (SELECT 1 FROM company_client a WHERE a.company_id = c.id AND a.client_id = ?))
                """, MAPPER, id, user.role(), user.id());
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Empresa no encontrada");
        return rows.getFirst();
    }
    @PostMapping("/{companyId}/clients/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t, @AuthenticationPrincipal CurrentUser user,
            @PathVariable UUID companyId, @PathVariable UUID clientId) {
        t.transactions().executeWithoutResult(status -> {
            validateAssignment(t, companyId, clientId);
            int count = t.jdbc().update("INSERT INTO company_client(company_id, client_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    companyId, clientId);
            if (count == 1) Audit.record(t, user.id(), "CLIENT_ASSIGNED:" + clientId, companyId);
        });
    }
    @DeleteMapping("/{companyId}/clients/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unassign(@RequestAttribute(TENANT_ATTRIBUTE) Tenant t, @AuthenticationPrincipal CurrentUser user,
            @PathVariable UUID companyId, @PathVariable UUID clientId) {
        t.transactions().executeWithoutResult(status -> {
            validateAssignment(t, companyId, clientId);
            int count = t.jdbc().update("DELETE FROM company_client WHERE company_id = ? AND client_id = ?", companyId, clientId);
            if (count == 1) Audit.record(t, user.id(), "CLIENT_UNASSIGNED:" + clientId, companyId);
        });
    }
    private void validateAssignment(Tenant t, UUID company, UUID client) {
        Integer count = t.jdbc().queryForObject("""
                SELECT count(*) FROM company c CROSS JOIN app_user u
                WHERE c.id = ? AND u.id = ? AND u.role = 'CLIENTE'
                """, Integer.class, company, client);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Empresa o cliente no encontrado");
    }
}
