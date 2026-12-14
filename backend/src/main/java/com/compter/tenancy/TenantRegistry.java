package com.compter.tenancy;

import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Component
@EnableConfigurationProperties(TenantRegistry.Settings.class)
public class TenantRegistry implements AutoCloseable {
    public record Tenant(JdbcTemplate jdbc, TransactionTemplate transactions) {}
    public record Database(String url, String username, String password) {}
    @ConfigurationProperties(prefix = "compter")
    public record Settings(Map<String, Database> extraTenants) {}
    private final Map<String, Tenant> tenants = new LinkedHashMap<>();
    private final java.util.Set<String> databases = new java.util.HashSet<>();
    private final Map<String, HikariDataSource> pools = new LinkedHashMap<>();

    public TenantRegistry(DataSource dataSource, Settings settings) {
        register("principal", dataSource);
        try {
            if (settings.extraTenants() != null) {
                settings.extraTenants().forEach((code, db) -> {
                    if (!code.matches("[a-z][a-z0-9-]{0,39}") || code.equals("principal")) {
                        throw new IllegalArgumentException("Código de despacho no válido");
                    }
                    HikariConfig config = new HikariConfig();
                    config.setJdbcUrl(db.url());
                    config.setUsername(db.username());
                    config.setPassword(db.password());
                    config.setMaximumPoolSize(5);
                    config.setPoolName("despacho-" + code);
                    HikariDataSource pool = new HikariDataSource(config);
                    pools.put(code, pool);
                    register(code, pool);
                });
            }
        } catch (RuntimeException ex) {
            close();
            throw ex;
        }
    }
    private void register(String code, DataSource ds) {
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        String identity = jdbc.queryForObject("SELECT current_database() || ':' || inet_server_addr()::text || ':' || inet_server_port()::text", String.class);
        if (!databases.add(identity)) throw new IllegalArgumentException("Cada despacho requiere una base de datos diferente");
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        tenants.put(code, new Tenant(new JdbcTemplate(ds),
                new TransactionTemplate(new DataSourceTransactionManager(ds))));
    }
    public Tenant require(String code) {
        Tenant tenant = code == null ? null : tenants.get(code);
        if (tenant == null) throw new ResponseStatusException(BAD_REQUEST,
                "Indica un despacho válido en X-Despacho");
        return tenant;
    }
    public Map<String, Tenant> all() { return Map.copyOf(tenants); }
    @Override public void close() { pools.values().forEach(HikariDataSource::close); }
}
