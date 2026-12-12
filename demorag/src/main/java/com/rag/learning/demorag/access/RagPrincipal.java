package com.rag.learning.demorag.access;

import java.util.EnumSet;
import java.util.Set;

/** An authenticated principal and its effective roles, resolved per request (ADR-0007). */
public record RagPrincipal(String subject, Set<Role> roles) {

    public RagPrincipal {
        if (!Subjects.isValid(subject)) {
            throw new IllegalArgumentException("invalid subject");
        }
        roles = Set.copyOf(roles);
    }

    public boolean has(Role role) {
        return roles.contains(role);
    }

    public boolean isAnonymous() {
        return Subjects.ANONYMOUS.equals(subject);
    }

    static Set<Role> withReader(Set<Role> assigned) {
        Set<Role> all = EnumSet.of(Role.READER);
        all.addAll(assigned);
        return all;
    }
}
