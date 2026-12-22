package dev.agentgw;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

@Component
public class AuditingAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final BearerTokenAuthenticationEntryPoint delegate = new BearerTokenAuthenticationEntryPoint();
    private final AuditLogger audit;

    public AuditingAuthenticationEntryPoint(AuditLogger audit) {
        this.audit = audit;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException exception) throws IOException, ServletException {
        audit.deny("authenticate", reasonFor(exception), null, null,
                AuditLogger.kv("method", request.getMethod(), "path", request.getRequestURI()));
        delegate.commence(request, response, exception);   // the normal 401 response, unchanged
    }

    static String reasonFor(AuthenticationException exception) {
        if (exception instanceof OAuth2AuthenticationException oauth) {
            String description = oauth.getError().getDescription();
            if (description == null || description.isBlank()) {
                return "invalid token";
            }
            if (description.contains("eyJ")) {
                return "invalid token";   // defence in depth: never let anything token-shaped into the log
            }
            return description;
        }
        if (exception instanceof InsufficientAuthenticationException) {
            return "no credentials presented";
        }
        return "authentication failed";
    }
}