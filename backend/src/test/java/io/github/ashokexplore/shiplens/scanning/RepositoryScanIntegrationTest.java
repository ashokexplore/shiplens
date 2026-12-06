package io.github.ashokexplore.shiplens.scanning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.scanning.application.ScanService;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.shared.domain.AuditEvent;
import io.github.ashokexplore.shiplens.shared.persistence.AuditEventJpaRepository;
import io.github.ashokexplore.shiplens.support.IntegrationTestBase;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Scans real repositories on disk into a real PostgreSQL through the public services. */
class RepositoryScanIntegrationTest extends IntegrationTestBase {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    @TempDir
    Path directory;

    @Autowired
    private ApplicationService applications;
    @Autowired
    private RepositoryRegistrationService repositories;
    @Autowired
    private ScanService scans;
    @Autowired
    private AuditEventJpaRepository auditEvents;
    @Autowired
    private JdbcTemplate jdbc;

    private TestGitRepository git;
    private String appCode;
    private String secondCommit;

    @BeforeEach
    void buildRepository() {
        appCode = "SCAN" + SEQUENCE.incrementAndGet();
        applications.register(appCode, "Scan test " + appCode, "Testing", null);
        git = TestGitRepository.init(directory);
        git.write("README.md", "# App\n").write("src/main/App.java", "class App {\n}\n")
                .commit("Add initial application", "Alice", "alice@example.com");
        secondCommit = git.write("src/main/App.java", "class App {\n  int a;\n}\n")
                .commit("Fix bug in App", "Bob", "BOB@example.com");
        git.lightweightTag("v1.0.0").lightweightTag("nightly");
    }

    @AfterEach
    void closeRepository() {
        git.close();
    }

    @Test
    void fullScanStoresCommitsFilesContributorsAndRefs() {
        CodeRepository repository = register("main");

        RepositoryScan scan = scanAndWait(repository, ScanType.FULL);

        assertThat(scan.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(scan.getCommitsScanned()).isEqualTo(2);
        assertThat(scan.getFilesScanned()).isEqualTo(3);
        assertThat(scan.getBranchesFound()).isEqualTo(1);
        assertThat(scan.getTagsFound()).isEqualTo(2);
        assertThat(scan.getHeadCommitSha()).isEqualTo(secondCommit);
        assertThat(scan.getBaseCommitSha()).isNull();
        assertThat(scan.getStartedAt()).isNotNull();
        assertThat(scan.getCompletedAt()).isNotNull();

        Map<String, Object> commit = jdbc.queryForMap(
                "select c.subject, c.files_changed, c.lines_added, c.lines_deleted, c.merge_commit, "
                        + "a.email, a.display_name from git_commit c join contributor a on a.id = c.author_id "
                        + "where c.repository_id = ? and c.sha = ?", repository.getId(), secondCommit);
        assertThat(commit).containsEntry("subject", "Fix bug in App")
                .containsEntry("files_changed", 1).containsEntry("lines_added", 1)
                .containsEntry("lines_deleted", 0).containsEntry("merge_commit", false)
                .containsEntry("email", "bob@example.com").containsEntry("display_name", "Bob");

        // commit_file carries the denormalised folder and commit date the hotspot queries rely on.
        assertThat(jdbc.queryForList(
                "select f.directory_path from commit_file f join git_commit c on c.id = f.commit_id "
                        + "where f.repository_id = ? and f.file_path = 'src/main/App.java' "
                        + "and f.committed_at = c.committed_at", String.class, repository.getId()))
                .containsExactly("src/main", "src/main");

        assertThat(jdbc.queryForList("select name from git_ref where repository_id = ? and release_tag",
                String.class, repository.getId())).containsExactly("v1.0.0");

        CodeRepository reloaded = repositories.get(repository.getId());
        assertThat(reloaded.getLastScannedCommitSha()).isEqualTo(secondCommit);
        assertThat(reloaded.getLastScannedAt()).isNotNull();
        assertThat(reloaded.getVersion()).as("a scan must not invalidate a user's open edit")
                .isEqualTo(repository.getVersion());

        List<AuditEvent> trail = auditEvents.findByEntityTypeAndEntityIdOrderByOccurredAtAsc(
                "RepositoryScan", String.valueOf(scan.getId()));
        assertThat(trail).extracting(AuditEvent::getAction).containsExactly("SCAN_REQUESTED", "SCAN_COMPLETED");
        assertThat(trail).allSatisfy(event -> assertThat(event.getActor()).isEqualTo(scan.getTriggeredBy()));
    }

    @Test
    void incrementalScanReadsOnlyCommitsAfterTheBaseline() {
        CodeRepository repository = register("main");
        scanAndWait(repository, ScanType.FULL);

        git.write("docs/guide.md", "Guide\n").commit("Add docs", "Alice", "alice@example.com");
        String head = git.write("README.md", "# App v2\n").commit("Update readme", "Carol", "carol@example.com");
        git.annotatedTag("v1.1.0", "Release 1.1.0");

        RepositoryScan incremental = scanAndWait(repository, ScanType.INCREMENTAL);

        assertThat(incremental.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(incremental.getCommitsScanned()).isEqualTo(2);
        assertThat(incremental.getBaseCommitSha()).isEqualTo(secondCommit);
        assertThat(incremental.getHeadCommitSha()).isEqualTo(head);
        assertThat(incremental.getTagsFound()).isEqualTo(3);
        assertThat(commitCount(repository)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from contributor where email in "
                + "('alice@example.com', 'bob@example.com', 'carol@example.com')", Integer.class)).isEqualTo(3);

        RepositoryScan nothingNew = scanAndWait(repository, ScanType.INCREMENTAL);
        assertThat(nothingNew.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(nothingNew.getCommitsScanned()).isZero();
        assertThat(commitCount(repository)).isEqualTo(4);
    }

    @Test
    void fullRescanRebuildsHistoryWithoutDuplicates() {
        CodeRepository repository = register("main");
        scanAndWait(repository, ScanType.FULL);

        RepositoryScan rescan = scanAndWait(repository, ScanType.FULL);

        assertThat(rescan.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(rescan.getCommitsScanned()).isEqualTo(2);
        assertThat(commitCount(repository)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from commit_file where repository_id = ?",
                Integer.class, repository.getId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from git_ref where repository_id = ?",
                Integer.class, repository.getId())).isEqualTo(3);
    }

    @Test
    void firstIncrementalScanBehavesAsAFullScan() {
        CodeRepository repository = register("main");

        RepositoryScan scan = scanAndWait(repository, ScanType.INCREMENTAL);

        assertThat(scan.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(scan.getCommitsScanned()).isEqualTo(2);
    }

    @Test
    void missingBranchFailsTheScanWithAReasonAndAnAuditEvent() {
        CodeRepository repository = register("release/9.9");

        RepositoryScan scan = scanAndWait(repository, ScanType.FULL);

        assertThat(scan.getStatus()).isEqualTo(ScanStatus.FAILED);
        assertThat(scan.getErrorMessage()).isEqualTo("Branch 'release/9.9' not found in repository.");
        assertThat(repositories.get(repository.getId()).getLastScannedCommitSha()).isNull();
        assertThat(auditEvents.findByEntityTypeAndEntityIdOrderByOccurredAtAsc("RepositoryScan",
                String.valueOf(scan.getId()))).extracting(AuditEvent::getAction)
                .containsExactly("SCAN_REQUESTED", "SCAN_FAILED");
    }

    @Test
    void rewrittenHistoryFailsIncrementalScanAndIsRepairedByFullRescan() {
        CodeRepository repository = register("main");
        scanAndWait(repository, ScanType.FULL);
        String amended = git.amend("Fix bug in App (amended)", "Bob", "bob@example.com");

        RepositoryScan incremental = scanAndWait(repository, ScanType.INCREMENTAL);
        assertThat(incremental.getStatus()).isEqualTo(ScanStatus.FAILED);
        assertThat(incremental.getErrorMessage()).contains("Run a full rescan");
        assertThat(commitCount(repository)).as("failed scan leaves stored history untouched").isEqualTo(2);

        RepositoryScan full = scanAndWait(repository, ScanType.FULL);
        assertThat(full.getStatus()).isEqualTo(ScanStatus.COMPLETED);
        assertThat(commitCount(repository)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from git_commit where repository_id = ? and sha = ?",
                Integer.class, repository.getId(), amended)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from git_commit where repository_id = ? and sha = ?",
                Integer.class, repository.getId(), secondCommit)).isZero();
    }

    private CodeRepository register(String branch) {
        return repositories.register(appCode, null, directory.toString(), null, branch);
    }

    private RepositoryScan scanAndWait(CodeRepository repository, ScanType type) {
        long scanId = scans.requestScan(repository.getId(), type).getId();
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(50))
                .until(() -> {
                    ScanStatus status = scans.get(scanId).getStatus();
                    return status == ScanStatus.COMPLETED || status == ScanStatus.FAILED;
                });
        return scans.get(scanId);
    }

    private int commitCount(CodeRepository repository) {
        return jdbc.queryForObject("select count(*) from git_commit where repository_id = ?",
                Integer.class, repository.getId());
    }
}
