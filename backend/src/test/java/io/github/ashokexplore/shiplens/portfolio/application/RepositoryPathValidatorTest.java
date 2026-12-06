package io.github.ashokexplore.shiplens.portfolio.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RepositoryPathValidatorTest {

    @TempDir
    Path root;

    private Path allowed;
    private Path repoInside;
    private Path repoOutside;

    @BeforeEach
    void createFolders() throws IOException {
        allowed = Files.createDirectories(root.resolve("allowed"));
        repoInside = Files.createDirectories(allowed.resolve("app"));
        Files.createDirectories(repoInside.resolve(".git"));
        repoOutside = Files.createDirectories(root.resolve("elsewhere/app"));
        Files.createDirectories(repoOutside.resolve(".git"));
    }

    @Test
    void acceptsAGitWorkingCopyAndReturnsItsCanonicalPath() throws IOException {
        Path viaDotDot = allowed.resolve("app/../app");

        assertThat(anyFolder().validate("  " + viaDotDot + "  ")).isEqualTo(repoInside.toRealPath());
    }

    @Test
    void rejectsBlankRelativeMissingAndNonGitPaths() throws IOException {
        Path plainFolder = Files.createDirectories(root.resolve("plain"));
        Path file = Files.writeString(root.resolve("file.txt"), "x");

        assertRejected(anyFolder(), " ", "required");
        assertRejected(anyFolder(), "repos/app", "absolute");
        assertRejected(anyFolder(), root.resolve("missing").toString(), "does not exist");
        assertRejected(anyFolder(), file.toString(), "must be a folder");
        assertRejected(anyFolder(), plainFolder.toString(), "not a Git working copy");
    }

    @Test
    void rejectsNetworkPathsWithoutTouchingThem() {
        assertRejected(anyFolder(), "\\\\fileserver\\share\\repo", "Network paths");
        assertRejected(anyFolder(), "//fileserver/share/repo", "Network paths");
    }

    @Test
    void enforcesAllowedRootsAfterResolvingTraversal() {
        RepositoryPathValidator restricted =
                new RepositoryPathValidator(new RepositoryAccessProperties(List.of(allowed.toString()), List.of(), null));

        assertThat(restricted.validate(repoInside.toString())).isNotNull();
        assertRejected(restricted, repoOutside.toString(), "outside the folders");
        // Starts inside the allowed root but escapes it with "..".
        assertRejected(restricted, allowed.resolve("../elsewhere/app").toString(), "outside the folders");
    }

    private static RepositoryPathValidator anyFolder() {
        return new RepositoryPathValidator(new RepositoryAccessProperties(List.of(), List.of(), null));
    }

    private static void assertRejected(RepositoryPathValidator validator, String path, String reason) {
        assertThatThrownBy(() -> validator.validate(path))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(reason);
    }
}
