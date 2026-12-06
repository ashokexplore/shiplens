package io.github.ashokexplore.shiplens.portfolio.application;

import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Decides whether a user-supplied folder may be read as a Git repository.
 *
 * <p>The path is untrusted input that the scanner will later read from disk, so it is
 * canonicalised (symbolic links and ".." resolved) before any check, must be a local absolute
 * folder holding a {@code .git} directory, and must sit under an allowed root when roots are
 * configured. Network (UNC) paths are refused: ShipLens is local-first, and touching a UNC
 * path would make this PC authenticate to whatever server the caller named.
 */
@Component
public class RepositoryPathValidator {

    private final List<Path> allowedRoots;

    public RepositoryPathValidator(RepositoryAccessProperties properties) {
        this.allowedRoots = properties.allowedRoots().stream()
                .map(RepositoryPathValidator::canonicalRoot)
                .toList();
    }

    /**
     * @return the canonical path to store and scan
     * @throws InvalidRequestException with a user-facing reason when the path is not acceptable
     */
    public Path validate(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new InvalidRequestException("Repository path is required.");
        }
        String trimmed = rawPath.strip();
        if (trimmed.startsWith("\\\\") || trimmed.startsWith("//")) {
            throw new InvalidRequestException(
                    "Network paths are not supported. Register a clone on a local drive.");
        }
        Path path;
        try {
            path = Path.of(trimmed);
        } catch (InvalidPathException e) {
            throw new InvalidRequestException("Repository path is not a valid path.");
        }
        if (!path.isAbsolute()) {
            throw new InvalidRequestException("Repository path must be absolute, for example C:\\Repos\\my-app.");
        }
        Path canonical;
        try {
            canonical = path.toRealPath();
        } catch (IOException | SecurityException e) {
            throw new InvalidRequestException("Repository path does not exist or cannot be read.");
        }
        if (!Files.isDirectory(canonical)) {
            throw new InvalidRequestException("Repository path must be a folder.");
        }
        if (!Files.isDirectory(canonical.resolve(".git"))) {
            throw new InvalidRequestException(
                    "Repository path is not a Git working copy (no .git folder found).");
        }
        if (!allowedRoots.isEmpty() && allowedRoots.stream().noneMatch(canonical::startsWith)) {
            throw new InvalidRequestException(
                    "Repository path is outside the folders ShipLens is configured to read.");
        }
        return canonical;
    }

    private static Path canonicalRoot(String root) {
        Path path = Path.of(root.strip()).toAbsolutePath().normalize();
        try {
            return path.toRealPath();
        } catch (IOException e) {
            // A root that does not exist yet simply matches nothing until it is created.
            return path;
        }
    }
}
