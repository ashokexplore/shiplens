package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.CommitData;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.FileChangeData;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.GitHistory;
import io.github.ashokexplore.shiplens.scanning.application.GitHistoryReader.RefData;
import io.github.ashokexplore.shiplens.scanning.application.ScanFailedException;
import io.github.ashokexplore.shiplens.scanning.domain.ChangeType;
import io.github.ashokexplore.shiplens.scanning.domain.RefType;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads a real repository built on disk; no database involved. */
class JGitHistoryReaderTest {

    @TempDir
    Path directory;

    private TestGitRepository repo;
    private GitHistory history;

    private String c1;
    private String c2;
    private String c3;
    private String c4;
    private String featureCommit;
    private String mainCommit;
    private String mergeCommit;

    @BeforeEach
    void buildRepository() {
        repo = TestGitRepository.init(directory);
        c1 = repo.write("README.md", "# App\nIntro\n")
                .write("src/App.java", "class App {\n  int a;\n}\n")
                .commit("Add initial application\n\nLonger body text.", "Alice", "Alice@Example.com");
        c2 = repo.write("src/App.java", "class App {\n  int b;\n  int c;\n}\n")
                .commit("Fix bug in App", "Bob", "bob@example.com");
        repo.lightweightTag("v1.0.0");
        c3 = repo.move("src/App.java", "src/core/Main.java")
                .commit("Rename App to Main", "Alice", "alice@example.com");
        c4 = repo.write("assets/logo.bin", new byte[] {0, 1, 2, 0, 3, 4, 0, 5})
                .delete("README.md")
                .commit("Add logo, drop readme", "Bob", "bob@example.com");
        repo.lightweightTag("nightly");
        repo.createBranch("feature");
        featureCommit = repo.write("feature.txt", "one\ntwo\n").commit("Implement feature", "Carol", "carol@example.com");
        repo.checkout("main");
        mainCommit = repo.write("other.txt", "x\n").commit("Add other file", "Alice", "alice@example.com");
        mergeCommit = repo.merge("feature", "Merge branch 'feature'");
        repo.annotatedTag("release-2.0", "Release 2.0");

        history = new JGitHistoryReader().open(directory);
    }

    @AfterEach
    void close() {
        history.close();
        repo.close();
    }

    @Test
    void readsEveryCommitOnTheBranchWithAuthorsDatesAndMessages() {
        Map<String, CommitData> commits = commitsFrom(history.resolveBranchHead("main"), null);

        assertThat(commits.keySet())
                .containsExactlyInAnyOrder(c1, c2, c3, c4, featureCommit, mainCommit, mergeCommit);
        CommitData first = commits.get(c1);
        assertThat(first.message()).startsWith("Add initial application").contains("Longer body text.");
        assertThat(first.authorName()).isEqualTo("Alice");
        assertThat(first.authorEmail()).isEqualTo("Alice@Example.com");
        assertThat(first.parentCount()).isZero();
        assertThat(first.committedAt()).isBefore(commits.get(c2).committedAt());
    }

    @Test
    void reportsAddedModifiedRenamedDeletedAndBinaryFilesWithLineCounts() {
        Map<String, CommitData> commits = commitsFrom(history.resolveBranchHead("main"), null);

        assertThat(file(commits.get(c1), "src/App.java"))
                .returns(ChangeType.ADDED, FileChangeData::changeType)
                .returns(3, FileChangeData::linesAdded)
                .returns(0, FileChangeData::linesDeleted);

        assertThat(file(commits.get(c2), "src/App.java"))
                .returns(ChangeType.MODIFIED, FileChangeData::changeType)
                .returns(2, FileChangeData::linesAdded)
                .returns(1, FileChangeData::linesDeleted);

        assertThat(commits.get(c3).files()).singleElement()
                .returns(ChangeType.RENAMED, FileChangeData::changeType)
                .returns("src/core/Main.java", FileChangeData::path)
                .returns("src/App.java", FileChangeData::previousPath)
                .returns(0, FileChangeData::linesAdded);

        assertThat(file(commits.get(c4), "assets/logo.bin"))
                .returns(ChangeType.ADDED, FileChangeData::changeType)
                .returns(true, FileChangeData::binary)
                .returns(0, FileChangeData::linesAdded);
        assertThat(file(commits.get(c4), "README.md"))
                .returns(ChangeType.DELETED, FileChangeData::changeType)
                .returns(2, FileChangeData::linesDeleted);
    }

    @Test
    void mergeCommitsCarryTwoParentsAndNoFileChanges() {
        CommitData merge = commitsFrom(mergeCommit, null).get(mergeCommit);

        assertThat(merge.parentCount()).isEqualTo(2);
        assertThat(merge.files()).isEmpty();
    }

    @Test
    void mainlineMergesComeWithTheCommitsTheyBroughtOntoTheBranch() {
        Map<String, List<String>> merges = new HashMap<>();
        history.forEachMainlineMerge(mergeCommit, null, merge -> merges.put(merge.sha(), merge.broughtIn()));
        assertThat(merges).as("commits made on main itself belong to no merge").containsOnlyKeys(mergeCommit);
        assertThat(merges.get(mergeCommit)).containsExactly(featureCommit);

        merges.clear();
        history.forEachMainlineMerge(mergeCommit, c4, merge -> merges.put(merge.sha(), merge.broughtIn()));
        assertThat(merges.get(mergeCommit)).containsExactly(featureCommit);

        merges.clear();
        history.forEachMainlineMerge(mergeCommit, mergeCommit, merge -> merges.put(merge.sha(), merge.broughtIn()));
        history.forEachMainlineMerge(c4, null, merge -> merges.put(merge.sha(), merge.broughtIn()));
        assertThat(merges).as("nothing new, and no merge before the feature branch").isEmpty();
    }

    @Test
    void incrementalRangeExcludesEverythingReachableFromTheBaseline() {
        assertThat(commitsFrom(mergeCommit, c4).keySet())
                .containsExactlyInAnyOrder(featureCommit, mainCommit, mergeCommit);
        assertThat(commitsFrom(mergeCommit, mergeCommit)).isEmpty();
    }

    @Test
    void listsBranchesAndTagsPeeledToTheirCommit() {
        List<RefData> refs = history.refs();

        assertThat(refs).filteredOn(ref -> ref.refType() == RefType.BRANCH)
                .extracting(RefData::name).containsExactlyInAnyOrder("main", "feature");
        assertThat(refs).filteredOn(ref -> ref.refType() == RefType.TAG)
                .extracting(RefData::name, RefData::targetSha)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("v1.0.0", c2),
                        org.assertj.core.groups.Tuple.tuple("nightly", c4),
                        org.assertj.core.groups.Tuple.tuple("release-2.0", mergeCommit));
        assertThat(refs).filteredOn(ref -> ref.refType() == RefType.TAG)
                .allSatisfy(tag -> assertThat(tag.taggedAt()).isNotNull());
    }

    @Test
    void knowsWhetherACommitIsStillPartOfTheBranch() {
        assertThat(history.isAncestor(c1, mergeCommit)).isTrue();
        assertThat(history.isAncestor(mergeCommit, c1)).isFalse();
        assertThat(history.isAncestor("f".repeat(40), mergeCommit)).isFalse();
    }

    @Test
    void missingBranchFailsWithAReadableReason() {
        assertThatThrownBy(() -> history.resolveBranchHead("does-not-exist"))
                .isInstanceOf(ScanFailedException.class)
                .hasMessage("Branch 'does-not-exist' not found in repository.");
    }

    @Test
    void folderWithoutGitDataCannotBeOpened(@TempDir Path empty) {
        assertThatThrownBy(() -> new JGitHistoryReader().open(empty))
                .isInstanceOf(ScanFailedException.class);
    }

    private Map<String, CommitData> commitsFrom(String head, String excluded) {
        List<CommitData> commits = new ArrayList<>();
        history.forEachCommit(head, excluded, commits::add);
        return commits.stream().collect(Collectors.toMap(CommitData::sha, Function.identity()));
    }

    private static FileChangeData file(CommitData commit, String path) {
        return commit.files().stream().filter(change -> change.path().equals(path)).findFirst().orElseThrow();
    }
}
