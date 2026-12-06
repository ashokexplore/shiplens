package io.github.ashokexplore.shiplens.shared.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Keeps the local application for the person at this computer.
 *
 * <p>ShipLens has no login: it listens on the loopback address only. A web page open in the
 * same browser can still reach a loopback address, so two things are checked on every request:
 *
 * <ul>
 *   <li>the address the request was sent to (the {@code Host} header) is one of this
 *       application's own names. A foreign web site that points its own name at 127.0.0.1
 *       (DNS rebinding) is refused, so it can never read the API;</li>
 *   <li>a request that changes something comes from this application's own pages. One sent by
 *       another site (cross-site request forgery) is refused.</li>
 * </ul>
 *
 * <p>Every response also carries the headers that tell the browser to keep the pages to
 * themselves: no framing, no content sniffing, no scripts or connections other than our own.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LocalRequestGuard extends OncePerRequestFilter {

    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    /** Angular Material sets styles from script, so inline styles are allowed; scripts are not. */
    private static final String CONTENT_POLICY = "default-src 'self'; script-src 'self'; style-src 'self'"
            + " 'unsafe-inline'; img-src 'self' data:; font-src 'self'; connect-src 'self'; object-src 'none';"
            + " base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    private final List<String> hosts;

    public LocalRequestGuard(
            @Value("${shiplens.web.allowed-hosts:localhost,127.0.0.1,[::1]}") List<String> hosts) {
        this.hosts = hosts.stream().map(host -> host.strip().toLowerCase(Locale.ROOT))
                .filter(host -> !host.isEmpty()).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        protect(response, request.getRequestURI());
        // A container platform's health and info probes reach the pod by its dynamic IP, so their
        // Host header can never be one of the configured names. These endpoints are read-only and
        // expose nothing sensitive (health details are hidden), so they skip the host-allowlist
        // and same-origin checks; every other request is still verified below.
        if (isProbe(request.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }
        String host = request.getServerName(); // The name in the Host header, without its port.
        if (host == null || !hosts.contains(bare(host))) {
            refuse(response, "This address is not one ShipLens answers to.");
            return;
        }
        if (!READS.contains(request.getMethod()) && !fromOurOwnPages(request)) {
            refuse(response, "The request did not come from ShipLens's own pages.");
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * A browser names the page a changing request came from; a tool such as curl names nothing.
     * The page must be served from the very address the request was sent to.
     */
    private static boolean fromOurOwnPages(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (site != null && !site.equals("same-origin") && !site.equals("none")) {
            return false;
        }
        String origin = request.getHeader("Origin");
        if (origin == null) {
            return true;
        }
        try {
            URI uri = new URI(origin);
            if (uri.getHost() == null || uri.getScheme() == null) {
                return false;
            }
            int port = uri.getPort() != -1 ? uri.getPort() : uri.getScheme().equalsIgnoreCase("https") ? 443 : 80;
            return bare(uri.getHost()).equals(bare(request.getServerName())) && port == request.getServerPort();
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** Container liveness/readiness endpoints, reachable by pod IP without a configured host. */
    private static boolean isProbe(String path) {
        return path.equals("/actuator/health") || path.startsWith("/actuator/health/")
                || path.equals("/actuator/info");
    }

    /** One spelling per host: lower case, and an IPv6 address always in its brackets. */
    private static String bare(String host) {
        String value = host.strip().toLowerCase(Locale.ROOT);
        return value.contains(":") && !value.startsWith("[") ? "[" + value + "]" : value;
    }

    private static void protect(HttpServletResponse response, String path) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy", CONTENT_POLICY);
        response.setHeader("Cross-Origin-Opener-Policy", "same-origin");
        response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
        response.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
        if (path.startsWith("/api/") || path.startsWith("/v3/") || path.startsWith("/actuator/")) {
            response.setHeader("Cache-Control", "no-store");
        }
    }

    private static void refuse(HttpServletResponse response, String reason) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"title\":\"Forbidden\",\"status\":403,\"detail\":\"" + reason + "\"}");
    }
}
