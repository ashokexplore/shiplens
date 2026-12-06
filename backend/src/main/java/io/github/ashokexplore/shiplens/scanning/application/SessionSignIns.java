package io.github.ashokexplore.shiplens.scanning.application;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;

/**
 * The sign-ins of one browser session: one token per host, held in that session's memory only.
 *
 * <p>When ShipLens is shared (deployed on a platform rather than run on one person's computer),
 * every person who opens it gets their own session, so a token one person gives is only ever
 * used for that person's scans. Nobody else can borrow it, see it, or sign it out. The tokens
 * are gone when the session ends (it times out, or the application stops).
 */
@Component
@SessionScope
public class SessionSignIns {

    private final Map<String, String> tokens = new ConcurrentHashMap<>();

    // Public, not package-private: the session-scoped proxy only routes public calls reliably.
    public boolean holds(String host) {
        return tokens.containsKey(host);
    }

    public Optional<String> token(String host) {
        return Optional.ofNullable(tokens.get(host));
    }

    public void put(String host, String token) {
        tokens.put(host, token);
    }

    public boolean remove(String host) {
        return tokens.remove(host) != null;
    }
}
