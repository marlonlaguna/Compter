package com.compter;

import com.compter.security.Tokens;
import com.compter.tenancy.TenantRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThat;

class CompterApplicationTests {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String OWNER = "contador@example.test";
    private static final String PASSWORD = "Compter-test-password-2026";
    private HttpClient client;
    private String base;

    @Test
    void accessAndCompaniesAreIsolatedBetweenTwoRealDatabases() throws Exception {
        String adminUrl = System.getenv().getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/compter_dev");
        String username = System.getenv().getOrDefault("DB_USERNAME", "compter_dev");
        String password = System.getenv("DB_PASSWORD");
        // Tests create and drop their own databases, never truncate application data.
        String prefix = "compter_test_" + UUID.randomUUID().toString().replace("-", "");
        String databaseA = prefix + "_a";
        String databaseB = prefix + "_b";
        String serverUrl = adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1);
        try (var admin = DriverManager.getConnection(adminUrl, username, password);
             var sql = admin.createStatement()) {
            sql.execute("CREATE DATABASE " + databaseA);
            try {
                sql.execute("CREATE DATABASE " + databaseB);
                try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
                     var context = SpringApplication.run(CompterApplication.class,
                        "--server.port=0",
                        "--spring.datasource.url=" + serverUrl + databaseA,
                        "--spring.datasource.username=" + username,
                        "--spring.datasource.password=" + password,
                        "--compter.extra-tenants.segundo.url=" + serverUrl + databaseB,
                        "--compter.extra-tenants.segundo.username=" + username,
                        "--compter.extra-tenants.segundo.password=" + password,
                        "--compter.bootstrap.enabled=true",
                        "--compter.bootstrap.email=" + OWNER,
                        "--compter.bootstrap.password=" + PASSWORD)) {
                    client = http;
                    base = "http://localhost:" + context.getEnvironment().getProperty("local.server.port");
                    check("GET", "/actuator/health", null, null, null, 200);
                    check("GET", "/api/companies", null, null, null, 400);
                    check("GET", "/api/companies", "unknown", null, null, 400);
                    check("GET", "/api/companies", "principal", null, null, 401);
                    check("GET", "/api/auth/me", "principal", "invalid-token", null, 401);
                    check("POST", "/api/auth/login", "principal", null,
                            Map.of("email", OWNER, "password", "incorrect"), 401);
                    String ownerA = login("principal", OWNER, PASSWORD);
                    String ownerB = login("segundo", OWNER, PASSWORD);
                    check("GET", "/api/auth/me", "principal", ownerA, null, 200);
                    check("GET", "/api/auth/me", "segundo", ownerA, null, 401);
                    check("GET", "/api/auth/me", "principal", ownerB, null, 401);
                    check("POST", "/api/companies", "principal", ownerA,
                            Map.of("name", "", "rtn", "bad"), 400);
                    String companyA = check("POST", "/api/companies", "principal", ownerA,
                            Map.of("name", "Empresa A", "rtn", "08011991000001"), 201).get("id").asText();
                    String unassigned = check("POST", "/api/companies", "principal", ownerA,
                            Map.of("name", "Otra empresa", "rtn", "08011991000002"), 201).get("id").asText();
                    check("POST", "/api/companies", "principal", ownerA,
                            Map.of("name", "Duplicada", "rtn", "08011991000001"), 409);
                    String companyB = check("POST", "/api/companies", "segundo", ownerB,
                            Map.of("name", "Empresa B", "rtn", "08011991000001"), 201).get("id").asText();
                    check("GET", "/api/companies/" + companyA, "segundo", ownerB, null, 404);
                    check("GET", "/api/companies/" + companyB, "principal", ownerA, null, 404);
                    assertThat(check("GET", "/api/companies", "segundo", ownerB, null, 200).size()).isEqualTo(1);

                    var invitation = check("POST", "/api/clients", "principal", ownerA,
                            Map.of("email", "cliente@example.test"), 201);
                    String clientId = invitation.get("clientId").asText();
                    String activation = invitation.get("invitationToken").asText();
                    check("POST", "/api/auth/login", "principal", null,
                            Map.of("email", "cliente@example.test", "password", PASSWORD), 401);
                    check("POST", "/api/auth/activate", "segundo", null,
                            Map.of("token", activation, "password", PASSWORD), 400);
                    check("POST", "/api/auth/activate", "principal", null,
                            Map.of("token", activation, "password", "short"), 400);
                    check("POST", "/api/auth/activate", "principal", null,
                            Map.of("token", activation, "password", PASSWORD), 204);
                    check("POST", "/api/auth/activate", "principal", null,
                            Map.of("token", activation, "password", PASSWORD), 400);
                    String customer = login("principal", "cliente@example.test", PASSWORD);
                    assertThat(check("GET", "/api/companies", "principal", customer, null, 200).size()).isZero();
                    check("GET", "/api/companies/" + companyA, "principal", customer, null, 404);
                    check("POST", "/api/companies", "principal", customer,
                            Map.of("name", "Forbidden", "rtn", "08011991000003"), 403);
                    check("GET", "/api/clients", "principal", customer, null, 403);
                    check("POST", "/api/clients", "principal", customer,
                            Map.of("email", "other@example.test"), 403);
                    String assignment = "/api/companies/" + companyA + "/clients/" + clientId;
                    check("POST", assignment, "principal", customer, null, 403);
                    check("POST", assignment, "segundo", ownerB, null, 404);
                    check("POST", assignment, "principal", ownerA, null, 204);
                    check("POST", assignment, "principal", ownerA, null, 204);
                    var accessible = check("GET", "/api/companies", "principal", customer, null, 200);
                    assertThat(accessible.size()).isEqualTo(1);
                    assertThat(accessible.get(0).get("id").asText()).isEqualTo(companyA);
                    assertThat(accessible.get(0).get("currency").asText()).isEqualTo("HNL");
                    check("GET", "/api/companies/" + companyA, "principal", customer, null, 200);
                    check("GET", "/api/companies/" + unassigned, "principal", customer, null, 404);
                    check("DELETE", assignment, "principal", customer, null, 403);
                    check("DELETE", assignment, "principal", ownerA, null, 204);
                    check("GET", "/api/companies/" + companyA, "principal", customer, null, 404);
                    check("POST", "/api/auth/logout", "principal", customer, null, 204);
                    check("GET", "/api/auth/me", "principal", customer, null, 401);

                    var tenant = context.getBean(TenantRegistry.class).require("principal");
                    String expired = login("principal", "cliente@example.test", PASSWORD);
                    tenant.jdbc().update("UPDATE auth_session SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE token_hash = ?", Tokens.hash(expired));
                    check("GET", "/api/auth/me", "principal", expired, null, 401);
                    for (int i = 0; i < 5; i++) check("POST", "/api/auth/login", "principal", null,
                            Map.of("email", "cliente@example.test", "password", "wrong"), 401);
                    check("POST", "/api/auth/login", "principal", null,
                            Map.of("email", "cliente@example.test", "password", PASSWORD), 401);
                    tenant.jdbc().update("UPDATE app_user SET locked_until = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE email = ?", "cliente@example.test");
                    login("principal", "cliente@example.test", PASSWORD);

                    var renewed = check("POST", "/api/clients", "principal", ownerA,
                            Map.of("email", "pending@example.test"), 201);
                    String oldInvitation = renewed.get("invitationToken").asText();
                    var newest = check("POST", "/api/clients", "principal", ownerA,
                            Map.of("email", "pending@example.test"), 201);
                    check("POST", "/api/auth/activate", "principal", null,
                            Map.of("token", oldInvitation, "password", PASSWORD), 400);
                    tenant.jdbc().update("UPDATE invitation SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute' WHERE token_hash = ?", Tokens.hash(newest.get("invitationToken").asText()));
                    check("POST", "/api/auth/activate", "principal", null,
                            Map.of("token", newest.get("invitationToken").asText(), "password", PASSWORD), 400);
                    assertThat(tenant.jdbc().queryForObject("SELECT count(*) FROM audit_event", Integer.class)).isGreaterThan(10);
                    String stored = tenant.jdbc().queryForObject("SELECT password_hash FROM app_user WHERE email = ?", String.class, OWNER);
                    assertThat(stored).startsWith("$2").isNotEqualTo(PASSWORD);
                    assertThat(tenant.jdbc().queryForObject("SELECT count(*) FROM auth_session WHERE token_hash = ?", Integer.class, ownerA)).isZero();
                    assertThat(context.getBean(TenantRegistry.class).require("segundo").jdbc()
                            .queryForObject("SELECT count(*) FROM company", Integer.class)).isEqualTo(1);
                } finally {
                    sql.execute("DROP DATABASE " + databaseB + " WITH (FORCE)");
                }
            } finally {
                sql.execute("DROP DATABASE " + databaseA + " WITH (FORCE)");
            }
        }
    }

    private String login(String tenant, String email, String password) throws Exception {
        return check("POST", "/api/auth/login", tenant, null,
                Map.of("email", email, "password", password), 200).get("accessToken").asText();
    }
    private JsonNode check(String method, String path, String tenant, String token, Object body, int status) throws Exception {
        var request = HttpRequest.newBuilder().uri(URI.create(base + path)).timeout(Duration.ofSeconds(20));
        if (tenant != null) request.header("X-Despacho", tenant);
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s (%s): %s", method, path, tenant, response.body()).isEqualTo(status);
        return response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body());
    }
}
