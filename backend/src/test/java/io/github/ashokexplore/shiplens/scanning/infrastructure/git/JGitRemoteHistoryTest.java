package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.GitHistory;
import io.github.ashokexplore.shiplens.scanning.application.ScanFailedException;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Fetches from a repository on disk standing in for the remote host; no network involved. */
class JGitRemoteHistoryTest {

    @TempDir
    Path origin;
    @TempDir
    Path cache;

    private final JGitRemoteHistory remote = new JGitRemoteHistory();
    private final JGitHistoryReader reader = new JGitHistoryReader();

    @Test
    void fetchesHistoryWithoutCheckingOutFilesAndAddsWhatIsNewLater() throws Exception {
        Path copy = cache.resolve("copy");
        try (TestGitRepository git = TestGitRepository.init(origin)) {
            git.write("src/App.java", "class App {\n}\n").commit("Add app", "Alice", "alice@example.com");
            String first = git.write("src/App.java", "class App {\n  int a;\n}\n")
                    .commit("Add field", "Alice", "alice@example.com");
            git.annotatedTag("v1.0.0", "Release 1.0.0");

            remote.fetch(copy, origin.toUri().toString(), "example.test", null);

            try (Stream<Path> entries = Files.list(copy)) {
                assertThat(entries.map(entry -> entry.getFileName().toString()))
                        .as("history only: nothing is checked out").containsExactly(".git");
            }
            try (GitHistory history = reader.open(copy)) {
                assertThat(history.resolveBranchHead("main")).isEqualTo(first);
                assertThat(history.refs()).anyMatch(ref -> ref.toString().contains("v1.0.0"));
            }

            String second = git.write("src/App.java", "class App {\n  int a;\n  int b;\n}\n")
                    .commit("Add second field", "Bob", "bob@example.com");
            remote.fetch(copy, origin.toUri().toString(), "example.test", null);

            try (GitHistory history = reader.open(copy)) {
                assertThat(history.resolveBranchHead("main")).isEqualTo(second);
                assertThat(history.isAncestor(first, second)).isTrue();
            }
        }
    }

    @Test
    void reportsAFailedFetchInWordsTheUserCanActOn() {
        Path missing = cache.resolve("no-such-repository");

        assertThatThrownBy(() -> remote.fetch(cache.resolve("copy"), missing.toUri().toString(), "example.test",
                "secret-token-value"))
                .isInstanceOf(ScanFailedException.class)
                .hasMessageContaining("example.test")
                .hasMessageNotContaining("secret-token-value");
    }
}
