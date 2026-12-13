package com.rag.learning.db.cli;

import org.flywaydb.core.api.CoreErrorCode;
import org.flywaydb.core.api.ErrorDetails;
import org.flywaydb.core.api.output.ValidateOutput;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Batch 2B: with V3 in the build, a failed V2 leaves V3 resolved but not applied. recover-v2 tolerates
 * exactly that (a later migration of this build's manifest that is only pending) and nothing else.
 */
class RecoverV2FilterTest {

    private static ValidateOutput output(String version, CoreErrorCode code) {
        return new ValidateOutput(version, "d", "f", new ErrorDetails(code, "m"));
    }

    @Test
    void onlyPendingLaterMigrationsOfThisBuildAreTolerated() {
        assertThat(RagDbCli.isPendingAfterV2(output("3", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED))).isTrue();
        assertThat(RagDbCli.isPendingAfterV2(output("4", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED))).isTrue();
        assertThat(RagDbCli.isPendingAfterV2(output("5", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED))).isTrue();

        assertThat(RagDbCli.isPendingAfterV2(output("1.2", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED)))
                .as("an earlier migration that is not applied").isFalse();
        assertThat(RagDbCli.isPendingAfterV2(output("2", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED))).isFalse();
        assertThat(RagDbCli.isPendingAfterV2(output("6", CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED)))
                .as("a version this build does not know").isFalse();
        assertThat(RagDbCli.isPendingAfterV2(output("3", CoreErrorCode.CHECKSUM_MISMATCH))).isFalse();
        assertThat(RagDbCli.isPendingAfterV2(output("3", CoreErrorCode.FAILED_VERSIONED_MIGRATION))).isFalse();
        assertThat(RagDbCli.isPendingAfterV2(output(null, CoreErrorCode.RESOLVED_VERSIONED_MIGRATION_NOT_APPLIED))).isFalse();
    }
}
