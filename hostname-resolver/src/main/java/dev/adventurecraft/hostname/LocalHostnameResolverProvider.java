package dev.adventurecraft.hostname;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.stream.Stream;

/**
 * Resolves this machine's own hostname to the loopback addresses, and every other name with Java's
 * built-in resolver.
 * <p>
 * Log4j looks up the hostname while starting (InetAddress.getLocalHost), before the game window
 * opens. On macOS that lookup takes 5 s when the hostname is not in /etc/hosts; this answers it the
 * way such an /etc/hosts entry would. Java finds this provider through ServiceLoader, so the jar
 * must be on the classpath the JVM starts with, not loaded later like a mod.
 */
public final class LocalHostnameResolverProvider extends InetAddressResolverProvider {
    private static final byte[] IPV4_LOOPBACK = {127, 0, 0, 1};
    private static final byte[] IPV6_LOOPBACK = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};

    @Override
    public InetAddressResolver get(Configuration configuration) {
        return new Resolver(configuration.builtinResolver(), configuration.lookupLocalHostName());
    }

    @Override
    public String name() {
        return "Local hostname to loopback";
    }

    private record Resolver(InetAddressResolver builtin, String localHostName) implements InetAddressResolver {
        @Override
        public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
            if (!host.equalsIgnoreCase(this.localHostName)) {
                return this.builtin.lookupByName(host, policy);
            }
            int flags = policy.characteristics();
            boolean ipv4 = (flags & LookupPolicy.IPV4) != 0;
            boolean ipv6 = (flags & LookupPolicy.IPV6) != 0;
            InetAddress v4 = InetAddress.getByAddress(host, IPV4_LOOPBACK);
            InetAddress v6 = InetAddress.getByAddress(host, IPV6_LOOPBACK);
            if (ipv4 && ipv6) {
                return (flags & LookupPolicy.IPV6_FIRST) != 0 ? Stream.of(v6, v4) : Stream.of(v4, v6);
            }
            return ipv6 ? Stream.of(v6) : Stream.of(v4);
        }

        @Override
        public String lookupByAddress(byte[] address) throws UnknownHostException {
            return this.builtin.lookupByAddress(address);
        }
    }
}
