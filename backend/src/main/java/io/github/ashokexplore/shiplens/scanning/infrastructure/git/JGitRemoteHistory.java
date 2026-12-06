package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import io.github.ashokexplore.shiplens.scanning.application.RemoteHistory;
import io.github.ashokexplore.shiplens.scanning.application.ScanFailedException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.net.ssl.SSLException;
import org.eclipse.jgit.api.FetchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.TagOpt;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.springframework.stereotype.Component;

/**
 * Fetches a remote repository's history with JGit into a folder that holds a Git database and
 * no checked-out files. Branches land under {@code refs/remotes/origin}, where the history
 * reader already looks.
 *
 * <p>Redirects are not followed, so the access token can only reach the host the link names.
 */
@Component
public class JGitRemoteHistory implements RemoteHistory {

    /** Any user name works with a token; this is the one GitHub documents. */
    private static final String TOKEN_USER = "x-access-token";
    private static final int TIMEOUT_SECONDS = 120;

    @Override
    public void fetch(Path folder, String url, String host, String token) {
        try {
            Files.createDirectories(folder);
            boolean exists = Files.isDirectory(folder.resolve(Constants.DOT_GIT));
            try (Git git = exists ? Git.open(folder.toFile()) : Git.init().setDirectory(folder.toFile()).call()) {
                StoredConfig config = git.getRepository().getConfig();
                config.setString("remote", Constants.DEFAULT_REMOTE_NAME, "url", url);
                config.setString("http", null, "followRedirects", "false");
                // Whatever the user's own Git settings say, the host's certificate is always checked.
                config.setBoolean("http", null, "sslVerify", true);
                config.save();
                FetchCommand fetch = git.fetch().setRemote(Constants.DEFAULT_REMOTE_NAME)
                        .setRefSpecs(new RefSpec("+refs/heads/*:refs/remotes/origin/*"),
                                new RefSpec("+refs/tags/*:refs/tags/*"))
                        .setTagOpt(TagOpt.NO_TAGS)
                        .setRemoveDeletedRefs(true)
                        .setTimeout(TIMEOUT_SECONDS);
                if (token != null) {
                    fetch.setCredentialsProvider(new UsernamePasswordCredentialsProvider(TOKEN_USER, token));
                }
                fetch.call();
            }
        } catch (GitAPIException | IOException | RuntimeException e) {
            throw new ScanFailedException(reason(e, host, token != null), e);
        }
    }

    /** A reason the user can act on. JGit's own text is logged with the cause, not shown. */
    private static String reason(Throwable error, String host, boolean signedIn) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SSLException) {
                return "The secure connection to " + host + " could not be verified. On a network that inspects"
                        + " TLS, start ShipLens with -Djavax.net.ssl.trustStoreType=Windows-ROOT.";
            }
        }
        String text = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
        if (text.contains("not authorized") || text.contains("authentication") || text.contains("not permitted")
                || text.contains("403")) {
            return signedIn
                    ? host + " refused the sign-in. Sign out and sign in again on the Repositories page, and check"
                            + " that your account may read this repository."
                    : "This repository needs a sign-in. Sign in to " + host + " on the Repositories page, then scan"
                            + " again.";
        }
        if (text.contains("not found") || text.contains("404")) {
            return "The repository was not found on " + host + ". Check the link"
                    + (signedIn ? " and that your account may read it." : "; if it is private, sign in first.");
        }
        return "The repository could not be fetched from " + host + ". Check the link and the network connection.";
    }
}
