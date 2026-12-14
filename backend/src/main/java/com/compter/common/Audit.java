package com.compter.common;
import java.util.UUID;
import com.compter.tenancy.TenantRegistry.Tenant;
public final class Audit {
    private Audit() {}
    public static void record(Tenant tenant, UUID actor, String action, UUID entity) {
        tenant.jdbc().update("INSERT INTO audit_event(id, actor_id, action, entity_id) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), actor, action, entity);
    }
}
