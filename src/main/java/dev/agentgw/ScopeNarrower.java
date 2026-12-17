package dev.agentgw;

import java.util.HashSet;
import java.util.Set;

public class ScopeNarrower {

    // Returns only the requested scopes that are also allowed.
    public static Set<String> narrow(Set<String> requested, Set<String> allowed) {
        Set<String> granted = new HashSet<>();
        for (String scope : requested) {
            if (allowed.contains(scope)) {
                granted.add(scope);
            }
        }
        return granted;
    }
}