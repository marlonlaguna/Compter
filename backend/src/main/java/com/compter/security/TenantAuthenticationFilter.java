package com.compter.security;

import com.compter.tenancy.TenantRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class TenantAuthenticationFilter extends OncePerRequestFilter {
    public static final String TENANT_ATTRIBUTE = "com.compter.tenant";
    private final TenantRegistry registry;
    public TenantAuthenticationFilter(TenantRegistry registry) { this.registry = registry; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/");
    }
    @Override protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String code = request.getHeader("X-Despacho");
        var tenant = registry.all().get(code == null ? "" : code);
        if (tenant == null) {
            response.setStatus(400);
            response.setContentType("application/json");
            response.getWriter().write("{\"message\":\"Indica un despacho válido en X-Despacho\"}");
            return;
        }
        request.setAttribute(TENANT_ATTRIBUTE, tenant);
        String bearer = request.getHeader("Authorization");
        if (bearer != null) {
            if (!bearer.startsWith("Bearer ") || bearer.length() > 200) {
                response.sendError(401); return;
            }
            var users = tenant.jdbc().query("""
                    SELECT u.id, u.email, u.role FROM auth_session s
                    JOIN app_user u ON u.id = s.user_id
                    WHERE s.token_hash = ? AND s.expires_at > CURRENT_TIMESTAMP AND u.active
                    """, (rs, n) -> new CurrentUser(rs.getObject("id", UUID.class),
                    rs.getString("email"), rs.getString("role")), Tokens.hash(bearer.substring(7)));
            if (users.isEmpty()) { response.sendError(401); return; }
            var user = users.getFirst();
            var auth = new UsernamePasswordAuthenticationToken(user, null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + user.role())));
            SecurityContextHolder.getContext().setAuthentication(auth);
        }
        try { chain.doFilter(request, response); }
        finally { SecurityContextHolder.clearContext(); }
    }
}
