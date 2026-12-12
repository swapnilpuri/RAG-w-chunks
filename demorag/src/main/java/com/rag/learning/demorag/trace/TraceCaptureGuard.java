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
        boolean loopback = false;
        if (serverAddress != null && !serverAddress.isBlank()) {
            try {
                loopback = InetAddress.getByName(serverAddress.trim()).isLoopbackAddress();
            } catch (UnknownHostException e) {
                loopback = false;
            }
        }
        if (!loopback) {
            throw new IllegalStateException("rag.trace.capture=FULL requires server.address to be a loopback address "
                    + "(for example 127.0.0.1), so raw questions and answers never leave this machine.");
        }
    }
}
