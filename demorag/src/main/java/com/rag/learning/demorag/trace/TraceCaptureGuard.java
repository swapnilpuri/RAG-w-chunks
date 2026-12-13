package com.rag.learning.demorag.trace;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * {@code rag.trace.capture=FULL} stores raw questions and answers, so it is refused at startup unless the
 * {@code dev} profile is active and the HTTP listener is bound to a loopback address: the same boundary as
 * the debug endpoints (SEC-002, ADR-0006 §4, THREAT_MODEL T-14).
 */
@Component
public class TraceCaptureGuard implements InitializingBean {

    private final TraceProperties properties;
    private final Environment environment;
    private final String serverAddress;

    public TraceCaptureGuard(TraceProperties properties, Environment environment,
                             @Value("${server.address:#{null}}") String serverAddress) {
        this.properties = properties;
        this.environment = environment;
        this.serverAddress = serverAddress;
    }

    @Override
    public void afterPropertiesSet() {
        check(properties.getCapture(), environment.acceptsProfiles(Profiles.of("dev")), serverAddress);
    }

    static void check(TraceCapture capture, boolean devProfile, String serverAddress) {
        if (capture != TraceCapture.FULL) {
            return;
        }
        if (!devProfile) {
            throw new IllegalStateException("rag.trace.capture=FULL stores raw questions and answers and is only "
                    + "allowed with the 'dev' profile on a loopback listener; use REDACTED (the default) or NONE.");
        }
        if (!isLoopbackLiteral(serverAddress)) {
            throw new IllegalStateException("rag.trace.capture=FULL requires server.address to be a loopback address "
                    + "(for example 127.0.0.1), so raw questions and answers never leave this machine.");
        }
    }

    /**
     * Whether the address is {@code localhost} or a loopback IP literal. Names are never resolved: the check
     * makes no DNS lookup (the hermetic egress guard) and cannot be redirected by a resolver.
     */
    static boolean isLoopbackLiteral(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        String a = address.trim();
        if (a.equalsIgnoreCase("localhost")) {
            return true;
        }
        if (a.startsWith("[") && a.endsWith("]")) {
            a = a.substring(1, a.length() - 1);
        }
        boolean ipv4 = a.matches("\\d{1,3}(\\.\\d{1,3}){3}");
        boolean ipv6 = a.contains(":") && a.matches("[0-9A-Fa-f:.]+");
        if (!ipv4 && !ipv6) {
            return false;
        }
        try {
            return InetAddress.getByName(a).isLoopbackAddress(); // a literal: parsed, not resolved
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
