package com.rag.learning.demorag.config;

/** Test access to the package-private startup checks of {@link SecurityConfig}. */
public final class SecurityConfigProbe {

    private SecurityConfigProbe() {
    }

    public static void validate(ApiSecurityProperties properties) {
        SecurityConfig.validate(properties);
    }

    public static void requireLoopback(String address) {
        SecurityConfig.requireLoopback(address);
    }
}
