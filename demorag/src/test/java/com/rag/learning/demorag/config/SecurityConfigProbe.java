package com.rag.learning.demorag.config;

/** Test access to the package-private checks of {@link SecurityConfig} and {@link ApiKeyFilter}. */
public final class SecurityConfigProbe {

    private SecurityConfigProbe() {
    }

    public static void validate(ApiSecurityProperties properties) {
        SecurityConfig.validate(properties);
    }

    public static void requireLoopback(String address) {
        SecurityConfig.requireLoopback(address);
    }

    public static void requireSharedManagementServer(String managementPort, String serverPort) {
        SecurityConfig.requireSharedManagementServer(managementPort, serverPort);
    }

    public static boolean isCanonical(String rawPath) {
        return ApiKeyFilter.isCanonical(rawPath);
    }
}
