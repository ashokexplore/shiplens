package io.github.ashokexplore.shiplens.portfolio.application;

import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Decides which repository links ShipLens may connect to, and where it keeps the history it
 * fetches from them.
 *
 * <p>A link is untrusted input that makes this computer open a connection, so it is accepted
 * only when it is a plain {@code https://host/owner/repository} link to a host on the
 * configured list. Links with a user name, password or token, a port, a query or anything but
 * an owner and a repository name are refused. Fetched history lives in a folder ShipLens
 * names itself, under one cache folder, so no caller chooses where files are written.
 */
@Component
public class RemoteRepositoryPolicy {

    private static final Logger LOG = LoggerFactory.getLogger(RemoteRepositoryPolicy.class);
    private static final Pattern OWNER_AND_NAME =
            Pattern.compile("^/([A-Za-z0-9][A-Za-z0-9._-]{0,99})/([A-Za-z0-9._-]{1,100}?)(?:\\.git)?/?$");

    private final List<String> hosts;
    private final Path cacheRoot;

    public RemoteRepositoryPolicy(RepositoryAccessProperties properties) {
        this.hosts = properties.remoteHosts().stream().map(host -> host.strip().toLowerCase(Locale.ROOT)).toList();
        this.cacheRoot = Path.of(properties.cacheDir()).toAbsolutePath().normalize();
    }

    /**
     * A link that passed every check.
     *
     * @param url  the link in its one accepted form, {@code https://host/owner/name.git}
     * @param name the repository's own name, used as its display name when none is given
     */
    public record Remote(String url, String host, String name) {
    }

    /** The hosts ShipLens may connect to. */
    public List<String> hosts() {
        return hosts;
    }

    public boolean allows(String host) {
        return host != null && hosts.contains(host.strip().toLowerCase(Locale.ROOT));
    }

    /**
     * @throws InvalidRequestException with a reason the user can act on when the link is refused
     */
    public Remote check(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new InvalidRequestException("Repository link is required.");
        }
        URI uri;
        try {
            uri = new URI(rawUrl.strip());
        } catch (URISyntaxException e) {
            throw new InvalidRequestException("Repository link is not a valid link.");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
            throw new InvalidRequestException(
                    "Repository link must start with https://, for example https://github.com/owner/repository.");
        }
        if (uri.getRawUserInfo() != null) {
            throw new InvalidRequestException(
                    "Repository link must not contain a user name, password or token. Sign in separately.");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (!hosts.contains(host)) {
            throw new InvalidRequestException("ShipLens is not set up to connect to " + host
                    + ". Allowed: " + String.join(", ", hosts) + ".");
        }
        if (uri.getPort() != -1 || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new InvalidRequestException("Repository link must be just https://" + host + "/owner/repository.");
        }
        Matcher path = OWNER_AND_NAME.matcher(uri.getRawPath() == null ? "" : uri.getRawPath());
        if (!path.matches() || path.group(2).equals(".") || path.group(2).equals("..")) {
            throw new InvalidRequestException("Repository link must be https://" + host + "/owner/repository.");
        }
        return new Remote("https://" + host + "/" + path.group(1) + "/" + path.group(2) + ".git", host,
                path.group(2));
    }

    /** A new, unused folder for one repository's fetched history. It is created on first fetch. */
    public Path newCopyFolder() {
        return cacheRoot.resolve(UUID.randomUUID().toString());
    }

    /**
     * The folder as ShipLens may use it: inside the cache folder and nowhere else.
     *
     * @throws InvalidRequestException when the stored path does not belong to the cache folder
     */
    public Path copyFolder(String storedPath) {
        Path folder = Path.of(storedPath).toAbsolutePath().normalize();
        if (!folder.startsWith(cacheRoot) || folder.equals(cacheRoot)) {
            throw new InvalidRequestException("The repository's stored history folder is not valid.");
        }
        return folder;
    }

    /** Deletes one repository's fetched history; failure is logged, never thrown. */
    public void discard(String storedPath) {
        try {
            Path folder = copyFolder(storedPath);
            if (!Files.isDirectory(folder)) {
                return;
            }
            Files.walkFileTree(folder, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    file.toFile().setWritable(true); // Git marks its object files read-only.
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                    Files.delete(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | RuntimeException e) {
            LOG.warn("Fetched history could not be deleted: {}", storedPath, e);
        }
    }
}
