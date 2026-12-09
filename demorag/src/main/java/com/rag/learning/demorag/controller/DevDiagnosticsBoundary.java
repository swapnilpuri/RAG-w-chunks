package com.rag.learning.demorag.controller;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Local-only boundary for development diagnostics (M1.1-A, SEC-002): the debug endpoints may only be
 * served by an HTTP listener bound to a loopback address. Anything else, including an unset
 * {@code server.address} (which binds all interfaces), stops the application from starting.
 */
final class DevDiagnosticsBoundary {

    private DevDiagnosticsBoundary() {
    }

    static void requireLoopbackListener(String serverAddress) {
        if (serverAddress == null || serverAddress.isBlank()) {
            throw new IllegalStateException("Debug endpoints are enabled (profile 'dev') but server.address is not set, "
                    + "so the HTTP listener would bind all interfaces. Set server.address=127.0.0.1.");
        }
        InetAddress address;
        try {
            address = InetAddress.getByName(serverAddress.trim());
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Debug endpoints are enabled (profile 'dev') but server.address '"
                    + serverAddress + "' cannot be resolved to a loopback address.", e);
        }
        if (!address.isLoopbackAddress()) {
            throw new IllegalStateException("Debug endpoints are enabled (profile 'dev') but server.address '"
                    + serverAddress + "' is not a loopback address. Set server.address=127.0.0.1.");
        }
    }
}
