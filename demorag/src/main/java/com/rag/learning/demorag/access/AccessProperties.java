package com.rag.learning.demorag.access;

import jakarta.validation.constraints.AssertTrue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/** {@code rag.access.*} (ADR-0007). */
@org.springframework.stereotype.Component
@ConfigurationProperties(prefix = "rag.access")
@Validated
public class AccessProperties {

    /**
     * Subjects that are administrators without a database row, so the first grant can be made through the
     * admin API (for example {@code apikey:key-0a1b2c3d}). Empty by default.
     */
    private List<String> bootstrapAdmins = new ArrayList<>();

    public List<String> getBootstrapAdmins() {
        return bootstrapAdmins;
    }

    public void setBootstrapAdmins(List<String> bootstrapAdmins) {
        this.bootstrapAdmins = bootstrapAdmins == null ? new ArrayList<>() : bootstrapAdmins;
    }

    @AssertTrue(message = "rag.access.bootstrap-admins must list valid, non-anonymous subjects")
    public boolean isBootstrapAdminsValid() {
        return bootstrapAdmins.stream().allMatch(s -> Subjects.isValid(s) && !Subjects.ANONYMOUS.equals(s));
    }
}
