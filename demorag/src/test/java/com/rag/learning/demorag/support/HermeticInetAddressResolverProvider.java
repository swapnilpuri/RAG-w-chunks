package com.rag.learning.demorag.support;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Test-only network boundary for the test JVM (M1.1-A, TEST-003 / AC-M1.4-04).
 *
 * <p>Registered through {@code META-INF/services/java.net.spi.InetAddressResolverProvider} on the
 * test classpath only (JEP 418), so it replaces host name resolution for the whole test JVM. Every
 * HTTP, gRPC or JDBC client resolves host names through {@link InetAddress}; any name other than
 * {@code localhost} or the machine's own host name is refused before a DNS query or a socket is
 * created. Provider host names such as {@code generativelanguage.googleapis.com} therefore can never
 * be reached from a test, whichever client library tries.
 *
 * <p>Limitation (documented in the M1.1-A review): connections to literal IP addresses do not use
 * name resolution and are not covered by this guard. CI adds a host-level blackhole for provider
 * host names as defence in depth, and local verification runs the tests with
 * {@code --network none}.
 */
public final class HermeticInetAddressResolverProvider extends InetAddressResolverProvider {

    /** Marker printed for every denied lookup and contained in every resulting exception. */
    public static final String MARKER = "HERMETIC-EGRESS-DENIED";

    private static final Set<String> DENIED_HOSTS = ConcurrentHashMap.newKeySet();
    private static volatile boolean installed;

    @Override
    public InetAddressResolver get(Configuration configuration) {
        installed = true;
        InetAddressResolver builtin = configuration.builtinResolver();
        String localHostName = configuration.lookupLocalHostName();
        return new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy lookupPolicy) throws UnknownHostException {
                if (isLocal(host, localHostName)) {
                    return builtin.lookupByName(host, lookupPolicy);
                }
                DENIED_HOSTS.add(host.toLowerCase(Locale.ROOT));
                // One write, newline included: println writes the text and the line separator
                // separately, and the forked-JVM output capture can interleave another thread's
                // output between them, gluing it to the host name the evidence check reads.
                System.err.print(MARKER + " host=" + host + System.lineSeparator());
                System.err.flush();
                throw new UnknownHostException(MARKER + ": outbound name resolution is denied in hermetic tests: " + host);
            }

            @Override
            public String lookupByAddress(byte[] addr) throws UnknownHostException {
                if (InetAddress.getByAddress(addr).isLoopbackAddress()) {
                    return builtin.lookupByAddress(addr);
                }
                throw new UnknownHostException(MARKER + ": reverse name resolution is denied in hermetic tests");
            }
        };
    }

    @Override
    public String name() {
        return "hermetic-test-egress-guard";
    }

    static boolean isLocal(String host, String localHostName) {
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("localhost") || h.endsWith(".localhost")
                || (localHostName != null && h.equals(localHostName.toLowerCase(Locale.ROOT)));
    }

    /** True once the JVM has loaded this provider as its resolver. */
    public static boolean isInstalled() {
        return installed;
    }

    /** Host names whose resolution was denied in this JVM so far (lower case). */
    public static Set<String> deniedHosts() {
        return Set.copyOf(DENIED_HOSTS);
    }
}
