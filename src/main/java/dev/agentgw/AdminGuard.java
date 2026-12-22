package dev.agentgw;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AdminGuard {

    private final Set<String> admins;

    public AdminGuard(@Value("${gateway.admin-users:admin}") String[] adminUsers) {
        this.admins = new HashSet<>(Arrays.asList(adminUsers));
    }

    public boolean isAdmin(Jwt jwt) {
        String user = jwt.getClaimAsString("preferred_username");
        return user != null && admins.contains(user);
    }
}