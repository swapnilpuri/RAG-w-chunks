package com.rag.learning.demorag.access;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** {@link AccessDirectory} on the V5 tables; read-only, parameterised statements only. */
@Component
public class JdbcAccessDirectory implements AccessDirectory {

    static final String READABLE_SQL = "SELECT kb.id FROM knowledge_base kb WHERE kb.visibility = 'OPEN' "
            + "OR EXISTS (SELECT 1 FROM kb_grant g WHERE g.kb_id = kb.id AND g.subject = ?) ORDER BY kb.id";
    static final String ROLES_SQL = "SELECT role FROM rag_principal_role WHERE subject = ? ORDER BY role";

    private final JdbcTemplate jdbc;

    public JdbcAccessDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> readableKnowledgeBases(String subject) {
        return jdbc.queryForList(READABLE_SQL, String.class, subject);
    }

    @Override
    public Set<Role> assignedRoles(String subject) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        for (String role : jdbc.queryForList(ROLES_SQL, String.class, subject)) {
            roles.add(Role.valueOf(role));
        }
        return roles;
    }
}
