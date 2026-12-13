package com.rag.learning.demorag.access;

import java.util.List;
import java.util.Set;

/** Read access to the V5 access tables (ADR-0007). */
public interface AccessDirectory {

    /** Knowledge bases the subject may read: every OPEN one plus those with a READ or WRITE grant. */
    List<String> readableKnowledgeBases(String subject);

    /** Roles assigned to the subject in {@code rag_principal_role} (without the implicit READER). */
    Set<Role> assignedRoles(String subject);
}
