package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import io.github.ashokexplore.shiplens.scanning.application.SignOnWindow;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Signs in through Git Credential Manager, the sign-in helper that is installed with Git. It
 * opens the host's own sign-on window (for GitHub: the browser sign-in, including an
 * organisation's single sign-on) and hands back the access the host granted.
 *
 * <p>The command line is fixed; the host is checked against the allowed hosts before it gets
 * here and is passed on standard input, never as an argument. What the helper prints is a
 * secret: it is parsed in memory and never logged.
 */
@Component
public class GitCredentialManagerSignOn implements SignOnWindow {

    private static final Logger log = LoggerFactory.getLogger(GitCredentialManagerSignOn.class);
    /** No fallback to a console or pop-up password prompt: the sign-on window or nothing. */
    private static final List<String> COMMAND = List.of("git", "-c", "core.askPass=", "credential", "fill");
    private static final long WAIT_MINUTES = 3;
    private static final int MAX_OUTPUT = 16 * 1024;

    @Override
    public String signIn(String host) {
        if (!host.matches("[a-z0-9][a-z0-9.-]{0,252}")) {
            throw new InvalidRequestException("ShipLens is not set up to connect to that host.");
        }
        Process process = start();
        try {
            try (OutputStream input = process.getOutputStream()) {
                input.write(("protocol=https\nhost=" + host + "\n\n").getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(WAIT_MINUTES, TimeUnit.MINUTES)) {
                throw new InvalidRequestException("The sign-in to " + host + " was not finished in "
                        + WAIT_MINUTES + " minutes. Choose Sign in to try again.");
            }
            String output = new String(process.getInputStream().readNBytes(MAX_OUTPUT), StandardCharsets.UTF_8);
            if (process.exitValue() != 0) {
                log.info("Sign-on window for {} ended with exit code {}", host, process.exitValue());
            }
            return secret(output).orElseThrow(() -> new InvalidRequestException("The sign-in to " + host
                    + " was cancelled or did not complete. Choose Sign in to try again."));
        } catch (IOException e) {
            throw new InvalidRequestException("The sign-in window for " + host + " could not be used.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InvalidRequestException("The sign-in to " + host + " was interrupted.");
        } finally {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    private static Process start() {
        ProcessBuilder builder = new ProcessBuilder(COMMAND);
        builder.directory(new File(System.getProperty("user.home")));
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().put("GIT_TERMINAL_PROMPT", "0");
        builder.environment().remove("GIT_ASKPASS");
        builder.environment().remove("SSH_ASKPASS");
        try {
            return builder.start();
        } catch (IOException e) {
            throw new InvalidRequestException("Sign-in through a window needs Git with Git Credential Manager"
                    + " on this computer, and it was not found. Install Git, or sign in with an access token.");
        }
    }

    /** The secret in the helper's answer: the {@code password=} line of its key=value output. */
    static Optional<String> secret(String output) {
        return output.lines()
                .filter(line -> line.startsWith("password="))
                .map(line -> line.substring("password=".length()).strip())
                .filter(value -> !value.isEmpty())
                .findFirst();
    }
}
