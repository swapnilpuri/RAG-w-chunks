package com.rag.learning.demorag.access;

import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

/**
 * Effective roles of a subject, read per request so a revocation applies to the next request (ADR-0007, T-09):
 * READER always; the assigned roles; ADMIN for configured bootstrap administrators. The anonymous principal
 * (security disabled) is a READER only, whatever the database says.
 */
@Component
public class PrincipalResolver {

    private final AccessDirectory directory;
    private final AccessProperties properties;

    public PrincipalResolver(AccessDirectory directory, AccessProperties properties) {
        this.directory = directory;
        this.properties = properties;
    }

    public RagPrincipal resolve(String subject) {
        if (!Subjects.isValid(subject) || Subjects.ANONYMOUS.equals(subject)) {
            return new RagPrincipal(Subjects.ANONYMOUS, Set.of(Role.READER));
        }
        Set<Role> roles = EnumSet.copyOf(RagPrincipal.withReader(directory.assignedRoles(subject)));
        if (properties.getBootstrapAdmins().contains(subject)) {
            roles.add(Role.ADMIN);
        }
        return new RagPrincipal(subject, roles);
    }
}
