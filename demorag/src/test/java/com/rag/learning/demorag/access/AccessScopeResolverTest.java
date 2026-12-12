package com.rag.learning.demorag.access;

import com.rag.learning.demorag.service.RetrievalScope;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** THREAT_MODEL T-10, T-11: scope narrowing never widens access and never reveals what exists. */
class AccessScopeResolverTest {

    static final String ALICE = "apikey:key-0000000a";
    static final String BOB = "apikey:key-0000000b";

    /** kb-default and kb-public are open; kb-hr is granted to Alice only. */
    static AccessDirectory directory(Map<String, Set<Role>> roles) {
        return new AccessDirectory() {
            @Override
            public List<String> readableKnowledgeBases(String subject) {
                return ALICE.equals(subject) ? List.of("kb-default", "kb-hr", "kb-public") : List.of("kb-default", "kb-public");
            }

            @Override
            public Set<Role> assignedRoles(String subject) {
                return roles.getOrDefault(subject, Set.of());
            }
        };
    }

    final AccessScopeResolver resolver = new AccessScopeResolver(directory(Map.of()));

    @Test
    void withoutARequestTheScopeIsEveryReadableKnowledgeBase() {
        assertThat(resolver.resolve(ALICE, List.of())).isEqualTo(new RetrievalScope(List.of("kb-default", "kb-hr", "kb-public"), ALICE));
        assertThat(resolver.resolve(BOB, null).knowledgeBaseIds()).containsExactly("kb-default", "kb-public");
    }

    @Test
    void aRequestNarrowsButNeverWidensAndUnknownOrForbiddenIdsAreDroppedSilently() {
        assertThat(resolver.resolve(BOB, List.of("kb-hr")).knowledgeBaseIds()).as("granted to someone else").isEmpty();
        assertThat(resolver.resolve(BOB, List.of("kb-missing")).knowledgeBaseIds()).as("does not exist").isEmpty();
        assertThat(resolver.resolve(BOB, List.of("kb-hr", "kb-public", "kb-public")).knowledgeBaseIds()).containsExactly("kb-public");
        assertThat(resolver.resolve(ALICE, List.of("kb-hr")).knowledgeBaseIds()).containsExactly("kb-hr");
        assertThat(resolver.resolve(BOB, List.of("'; DROP TABLE x; --", "kb-default")).knowledgeBaseIds())
                .as("malformed ids never reach SQL").containsExactly("kb-default");
    }

    @Test
    void forbiddenAndMissingKnowledgeBasesAreIndistinguishable() {
        assertThat(resolver.resolve(BOB, List.of("kb-hr"))).isEqualTo(resolver.resolve(BOB, List.of("kb-missing")));
    }

    @Test
    void anInvalidSubjectIsTreatedAsAnonymous() {
        RetrievalScope scope = resolver.resolve("apikey:the-raw-key", List.of());
        assertThat(scope.subject()).isEqualTo(Subjects.ANONYMOUS);
        assertThat(scope.knowledgeBaseIds()).containsExactly("kb-default", "kb-public");
    }

    @Test
    void rolesAreReaderPlusAssignedPlusBootstrapAdminsAndAnonymousIsOnlyAReader() {
        AccessProperties properties = new AccessProperties();
        properties.setBootstrapAdmins(List.of(BOB));
        PrincipalResolver principals = new PrincipalResolver(
                directory(Map.of(ALICE, EnumSet.of(Role.EVALUATOR), Subjects.ANONYMOUS, EnumSet.of(Role.ADMIN))), properties);
        assertThat(principals.resolve(ALICE).roles()).containsExactlyInAnyOrder(Role.READER, Role.EVALUATOR);
        assertThat(principals.resolve(BOB).roles()).containsExactlyInAnyOrder(Role.READER, Role.ADMIN);
        assertThat(principals.resolve(Subjects.ANONYMOUS).roles()).as("a database row never elevates anonymous")
                .containsExactly(Role.READER);
        assertThat(principals.resolve("garbage").subject()).isEqualTo(Subjects.ANONYMOUS);
    }

    @Test
    void bootstrapAdminsMustBeValidNonAnonymousSubjects() {
        AccessProperties properties = new AccessProperties();
        properties.setBootstrapAdmins(List.of(ALICE));
        assertThat(properties.isBootstrapAdminsValid()).isTrue();
        properties.setBootstrapAdmins(List.of(Subjects.ANONYMOUS));
        assertThat(properties.isBootstrapAdminsValid()).isFalse();
        properties.setBootstrapAdmins(List.of("admin"));
        assertThat(properties.isBootstrapAdminsValid()).isFalse();
    }

    @Test
    void apiKeySubjectsAreFingerprintsOnly() {
        assertThat(Subjects.ofApiKey("key-0a1b2c3d")).isEqualTo("apikey:key-0a1b2c3d");
        assertThatThrownBy(() -> Subjects.ofApiKey("sk-live-secret")).isInstanceOf(IllegalArgumentException.class);
        assertThat(Subjects.of(null)).isEqualTo(Subjects.ANONYMOUS);
    }
}
