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
import io.github.ashokexplore.shiplens.support.IntegrationTestBase;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Opt-in throughput measurement, not a pass/fail gate: {@code gradle test -Pshiplens.perf=true}.
 * Builds a synthetic repository and reports how fast a full scan stores it.
 */
@EnabledIfSystemProperty(named = "shiplens.perf", matches = "true")
class ScanVolumeTest extends IntegrationTestBase {

    private static final int COMMITS = 300;

    @Autowired
    private ApplicationService applications;
    @Autowired
    private RepositoryRegistrationService repositories;
    @Autowired
    private ScanService scans;

    @Test
    void measuresFullScanThroughput(@TempDir Path directory) {
        try (TestGitRepository git = TestGitRepository.init(directory)) {
            for (int i = 0; i < COMMITS; i++) {
                git.write("module" + (i % 20) + "/File" + (i % 60) + ".java", "class F {\n  int v = " + i + ";\n}\n")
                        .write("module" + (i % 7) + "/Other" + (i % 40) + ".java", "// " + i + "\n")
                        .commit("Change " + i, "Dev " + (i % 12), "dev" + (i % 12) + "@example.com");
            }
            git.pack();
            applications.register("PERF", "Volume test", null, null);
            CodeRepository repository = repositories.register("PERF", null, directory.toString(), null, "main");

            long started = System.nanoTime();
            long scanId = scans.requestScan(repository.getId(), ScanType.FULL).getId();
            await().atMost(Duration.ofMinutes(10)).pollInterval(Duration.ofMillis(200))
                    .until(() -> scans.get(scanId).getStatus() != ScanStatus.QUEUED
                            && scans.get(scanId).getStatus() != ScanStatus.RUNNING);
            double seconds = (System.nanoTime() - started) / 1_000_000_000.0;

            RepositoryScan scan = scans.get(scanId);
            assertThat(scan.getStatus()).isEqualTo(ScanStatus.COMPLETED);
            assertThat(scan.getCommitsScanned()).isEqualTo(COMMITS);
            System.out.printf("VOLUME: %d commits, %d file changes in %.1f s = %.0f commits/s%n",
                    scan.getCommitsScanned(), scan.getFilesScanned(), seconds, scan.getCommitsScanned() / seconds);
        }
    }
}
