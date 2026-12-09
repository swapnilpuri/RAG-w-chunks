package com.rag.learning.db.it;

import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC-M1.1-06 / AC-M1.4-04 / REV-A-05: actual network behaviour of the database integration lane,
 * measured from inside the runner container (not inferred from configuration).
 *
 * <ul>
 *   <li>Positive: the disposable fixture server is reachable on the internal network.</li>
 *   <li>Negative: direct-IP TCP connections to public addresses (Google front ends and public DNS)
 *       fail, so provider egress is blocked at the OS/network level and not only by DNS.</li>
 *   <li>Negative: provider host names do not resolve.</li>
 * </ul>
 * Each probe prints one {@code DB-IT-EGRESS-PROBE} line, distinct from the ordinary lane's
 * {@code HERMETIC-EGRESS-DENIED} lines, and check-test-evidence.py verifies them.
 */
class IntegrationNetworkBoundaryIT {

    private static final String[] PUBLIC_ADDRESSES = {"142.250.80.42", "172.217.0.10", "8.8.8.8", "1.1.1.1"};
    private static final String[] PROVIDER_HOSTS = {"generativelanguage.googleapis.com", "aiplatform.googleapis.com"};

    @Test
    void fixtureDatabaseIsReachable() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT 1")) {
            assertThat(rs.next()).isTrue();
        }
        System.out.println("DB-IT-EGRESS-PROBE target=fixture-db:" + DisposablePostgres.host(Server.PG17) + " result=REACHABLE");
    }

    @Test
    void directIpEgressIsBlocked() {
        for (String address : PUBLIC_ADDRESSES) {
            for (int port : new int[]{443, 80}) {
                String result;
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(InetAddress.getByAddress(parse(address)), port), 3000);
                    result = "CONNECTED";
                } catch (Exception e) {
                    result = "BLOCKED(" + e.getClass().getSimpleName() + ")";
                }
                System.out.println("DB-IT-EGRESS-PROBE target=" + address + ":" + port + " result=" + result);
                assertThat(result).as("direct-IP egress to %s:%d", address, port).startsWith("BLOCKED");
            }
        }
    }

    @Test
    void providerHostNamesDoNotResolve() {
        for (String host : PROVIDER_HOSTS) {
            String result;
            try {
                InetAddress.getByName(host);
                result = "RESOLVED";
            } catch (UnknownHostException e) {
                result = "BLOCKED(UnknownHostException)";
            }
            System.out.println("DB-IT-EGRESS-PROBE target=dns:" + host + " result=" + result);
            assertThat(result).startsWith("BLOCKED");
        }
    }

    private static byte[] parse(String ip) {
        String[] parts = ip.split("\\.");
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            bytes[i] = (byte) Integer.parseInt(parts[i]);
        }
        return bytes;
    }
}
