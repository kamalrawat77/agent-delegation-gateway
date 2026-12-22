package dev.agentgw;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

@Component
public class AuditingAccessDeniedHandler implements AccessDeniedHandler {

    private final BearerTokenAccessDeniedHandler delegate = new BearerTokenAccessDeniedHandler();
    private final AuditLogger audit;

    public AuditingAccessDeniedHandler(AuditLogger audit) {
        this.audit = audit;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException, ServletException {
        String user = null;
        String agent = null;
        String tokenId = null;
        String tokenScope = null;

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            user = jwt.getSubject();
            tokenId = jwt.getId();
            tokenScope = jwt.getClaimAsString("scope");
            Map<String, Object> act = jwt.getClaimAsMap("act");
            if (act != null && act.get("sub") != null) {
                agent = String.valueOf(act.get("sub"));
            }
        }

        audit.deny("authorize", "access denied", user, agent, AuditLogger.kv(
                "method", request.getMethod(),
                "path", request.getRequestURI(),
                "tokenId", tokenId,
                "tokenScope", tokenScope));
        delegate.handle(request, response, exception);
    }
}