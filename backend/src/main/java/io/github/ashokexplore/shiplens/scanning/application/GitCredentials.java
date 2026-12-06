package io.github.ashokexplore.shiplens.scanning.application;

import io.github.ashokexplore.shiplens.portfolio.application.RemoteRepositoryPolicy;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The sign-ins used to fetch repositories by their link: one per allowed host and per browser
 * session, obtained through the host's own sign-on window or given as an access token.
 *
 * <p>Tokens are secrets. They are held in memory only: never written to the database, a file,
 * the audit trail or a log, and never returned by any API. Each belongs to the browser session
 * that gave it, so on a shared deployment one person's token is never used for another
 * person's scans. They are gone when the session ends or the application stops, and the user
 * signs in again. A token is only ever sent to the host it was given for.
 *
 * <p>The sign-on window opens on the computer ShipLens runs on, so it only makes sense when that
 * is the user's own computer. A deployed ShipLens turns it off
 * ({@code shiplens.git.sign-on-window=false}) and asks for an access token instead.
 */
@Component
public class GitCredentials {

    private static final int MAX_TOKEN_LENGTH = 255;

    private final RemoteRepositoryPolicy policy;
    private final AuditTrail auditTrail;
    private final SignOnWindow signOnWindow;
    private final SessionSignIns signIns;
    private final boolean windowAvailable;
    /** Hosts whose sign-on window is open right now: one window per host at a time. */
    private final Set<String> signingIn = ConcurrentHashMap.newKeySet();

    public GitCredentials(RemoteRepositoryPolicy policy, AuditTrail auditTrail, SignOnWindow signOnWindow,
            SessionSignIns signIns, @Value("${shiplens.git.sign-on-window:true}") boolean windowAvailable) {
        this.policy = policy;
        this.auditTrail = auditTrail;
        this.signOnWindow = signOnWindow;
        this.signIns = signIns;
        this.windowAvailable = windowAvailable;
    }

    /**
     * @param signedIn        whether this session holds a token for the host; the token itself is
     *                        never exposed
     * @param windowAvailable whether the host's sign-on window can be used, or a token is needed
     */
    public record HostStatus(String host, boolean signedIn, boolean windowAvailable) {
    }

    public List<HostStatus> hosts() {
        return policy.hosts().stream().map(this::status).toList();
    }

    private HostStatus status(String host) {
        return new HostStatus(host, signIns.holds(host), windowAvailable);
    }

    public HostStatus signIn(String host, String token) {
        String name = allowed(host);
        if (token == null || token.isBlank()) {
            throw new InvalidRequestException("An access token is required.");
        }
        String secret = token.strip();
        if (!usable(secret)) {
            throw new InvalidRequestException("The access token is not valid: paste it exactly as it was issued.");
        }
        return hold(name, secret, "access token");
    }

    /**
     * Signs in through the host's own sign-on window on this computer, and waits for the user to
     * finish there. Nothing is typed into ShipLens.
     */
    public HostStatus signInThroughWindow(String host) {
        String name = allowed(host);
        if (!windowAvailable) {
            throw new InvalidRequestException("Signing in through a window is not available here, because ShipLens"
                    + " is not running on your computer. Sign in with an access token instead.");
        }
        if (!signingIn.add(name)) {
            throw new InvalidRequestException("A sign-in window for " + name + " is already open. Finish"
                    + " signing in there.");
        }
        try {
            String secret = signOnWindow.signIn(name);
            if (secret == null || !usable(secret)) {
                throw new InvalidRequestException("The sign-in to " + name + " did not complete. Try again.");
            }
            return hold(name, secret, "sign-on window");
        } finally {
            signingIn.remove(name);
        }
    }

    private HostStatus hold(String name, String secret, String method) {
        signIns.put(name, secret);
        auditTrail.record("GIT_HOST_SIGNED_IN", "GitHost", name, Map.of("host", name, "method", method));
        return status(name);
    }

    private static boolean usable(String secret) {
        return !secret.isEmpty() && secret.length() <= MAX_TOKEN_LENGTH
                && secret.chars().allMatch(c -> c > 0x20 && c < 0x7f);
    }

    public HostStatus signOut(String host) {
        String name = allowed(host);
        if (signIns.remove(name)) {
            auditTrail.record("GIT_HOST_SIGNED_OUT", "GitHost", name, Map.of("host", name));
        }
        return status(name);
    }

    /**
     * The token the current browser session holds for the host of this link, if any. Must be
     * called while handling that session's request: a scan runs later, on another thread, so its
     * token is taken here and handed to it.
     */
    Optional<String> tokenForLink(String remoteUrl) {
        if (remoteUrl == null) {
            return Optional.empty();
        }
        try {
            return signIns.token(policy.check(remoteUrl).host().toLowerCase(Locale.ROOT));
        } catch (InvalidRequestException e) {
            // The link is no longer allowed; the scan itself checks it again and says why.
            return Optional.empty();
        }
    }

    private String allowed(String host) {
        if (!policy.allows(host)) {
            throw new InvalidRequestException("ShipLens is not set up to connect to that host.");
        }
        return host.strip().toLowerCase(Locale.ROOT);
    }
}
