package io.github.ashokexplore.shiplens.intelligence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.scanning.application.ScanService;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.support.IntegrationTestBase;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The delivery showcase end to end. The scanned history has three chapters:
 * <ul>
 *   <li>100 days ago: the initial commit by Alice, including a 400-line legacy file and docs</li>
 *   <li>30-59 days ago: five feature commits by Bob (3), Carol (1) and Alice (1); release v1.0.0</li>
 *   <li>the last 30 days: seven commits, six by Alice — four fixes to Intake.java, one fix by
 *       Bob, one security upgrade, and the removal of the legacy file; release v1.1.0</li>
 * </ul>
 */
class IntelligenceIntegrationTest extends IntegrationTestBase {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final String INTAKE = "src/orders/Intake.java";
    private static final String INVOICE = "src/billing/Invoice.java";
    private static final String LEGACY = "src/legacy/Old.java";
    private static final String GUIDE = "docs/guide.md";

    @TempDir
    Path directory;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private ApplicationService applications;
    @Autowired
    private RepositoryRegistrationService repositories;
    @Autowired
    private ScanService scans;
    @Autowired
    private JdbcTemplate jdbc;

    private TestGitRepository git;
    private String appCode;
    private long repositoryId;

    @BeforeEach
    void scanAKnownHistory() {
        appCode = "INT" + SEQUENCE.incrementAndGet();
        applications.register(appCode, "Intelligence test", "Testing", null);
        git = TestGitRepository.init(directory);

        git.at(daysAgo(100)).write("README.md", "# App\n").write(INTAKE, "class Intake {\n}\n")
                .write(INVOICE, "class Invoice {\n}\n").write(GUIDE, "Guide\n")
                .write(LEGACY, "// legacy line\n".repeat(400))
                .commit("Add initial application", "Alice", "alice@example.com");

        git.at(daysAgo(55)).write(INVOICE, "class Invoice {\n  int a;\n}\n")
                .commit("Implement billing export", "Bob", "bob@example.com");
        git.at(daysAgo(50)).write(INVOICE, "class Invoice {\n  int a;\n  int b;\n}\n")
                .commit("Add invoice total", "Bob", "bob@example.com");
        git.at(daysAgo(45)).write(GUIDE, "Guide\nMore\n")
                .commit("Add user guide", "Carol", "carol@example.com");
        git.at(daysAgo(40)).write(INVOICE, "class Invoice {\n  int a;\n  int b;\n  int c;\n}\n")
                .commit("Implement tax rules", "Bob", "bob@example.com");
        git.at(daysAgo(35)).write(INTAKE, "class Intake {\n  int a;\n}\n")
                .commit("Add intake screen", "Alice", "alice@example.com");
        git.at(daysAgo(33)).annotatedTag("v1.0.0", "Release 1.0.0");

        git.at(daysAgo(25)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n}\n")
                .commit("Fix bug in intake", "Alice", "alice@example.com");
        git.at(daysAgo(22)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n  int c;\n}\n")
                .commit("Fix intake again", "Alice", "alice@example.com");
        git.at(daysAgo(18)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n  int c;\n  int d;\n}\n")
                .commit("Fix intake parsing", "Alice", "alice@example.com");
        git.at(daysAgo(14)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n  int c;\n  int d;\n  int e;\n}\n")
                .commit("Fix intake validation", "Alice", "alice@example.com");
        git.at(daysAgo(10)).write(INVOICE, "class Invoice {\n  int a;\n  int b;\n  int c;\n  int d;\n}\n")
                .commit("Fix invoice rounding", "Bob", "bob@example.com");
        git.at(daysAgo(6)).write("build.gradle", "// build\n")
                .commit("Upgrade dependency for CVE-2026-1234", "Alice", "alice@example.com");
        git.at(daysAgo(3)).delete(LEGACY).commit("Remove legacy code", "Alice", "alice@example.com");
        git.at(daysAgo(2)).annotatedTag("v1.1.0", "Release 1.1.0");

        repositoryId = repositories.register(appCode, null, directory.toString(), null, "main").getId();
        scanAndWaitForIntelligence(ScanType.FULL);
    }

    @AfterEach
    void closeRepository() {
        git.close();
    }

    @Test
    void showcaseGroupsDeliveryIntoBusinessThemesPerRelease() throws Exception {
        JsonNode showcase = getJson("/api/v1/applications/" + appCode + "/showcase?window=LAST_90_DAYS");

        assertThat(showcase.at("/totals/releases").asInt()).isEqualTo(2);
        assertThat(showcase.at("/totals/changes").asInt()).isEqualTo(12);
        assertThat(showcase.at("/totals/contributors").asInt()).isEqualTo(3);
        assertThat(showcase.has("risk")).isFalse();
        assertThat(showcase.at("/repositories/0/changes").asInt()).isEqualTo(13);
        assertThat(showcase.at("/repositories/0/releases").asInt()).isEqualTo(2);

        int themeCommits = 0;
        for (JsonNode theme : showcase.get("themes")) {
            themeCommits += theme.get("changes").asInt();
            assertThat(theme.get("benefit").asText()).isNotBlank();
        }
        assertThat(themeCommits).isEqualTo(12);

        // Every change merged to main is a deployment, newest first, with or without a tag.
        JsonNode deployments = showcase.get("deployments");
        assertThat(deployments).hasSize(12);
        List<String> tagged = new ArrayList<>();
        for (JsonNode deployment : deployments) {
            assertThat(deployment.get("title").asText()).isNotBlank();
            assertThat(deployment.at("/groups/0/changes")).hasSize(1);
            assertThat(deployment.at("/groups/0/benefit").asText()).as("the benefit names the change")
                    .startsWith("With “" + deployment.at("/groups/0/changes/0").asText() + "”, this deployment ");
            assertThat(deployment.has("engineers")).isFalse();
            deployment.get("tags").forEach(tag -> tagged.add(tag.asText()));
        }
        assertThat(tagged).contains("v1.1.0", "v1.0.0");
        assertThat(deployments.get(0).get("release").asText()).isEqualTo("v1.1.0");
        assertThat(deployments.get(0).get("deployedAt").asText())
                .isGreaterThanOrEqualTo(deployments.get(11).get("deployedAt").asText());

        JsonNode latest = showcase.at("/releases/0");
        assertThat(latest.get("tagName").asText()).isEqualTo("v1.1.0");
        assertThat(latest.get("changes").asInt()).isEqualTo(7);
        assertThat(latest.at("/themes/0/key").asText()).isEqualTo("QUALITY");
        assertThat(latest.at("/themes/0/changes").asInt()).isEqualTo(5);
        assertThat(latest.at("/themes/0/percentage").asDouble()).isEqualTo(71.4);
        latest.get("highlights").forEach(subject -> assertThat(subject.asText()).doesNotStartWith("Fix"));
        assertThat(latest.get("highlights")).isNotEmpty();

        // The first release owns everything before it, including history older than the window.
        JsonNode first = showcase.at("/releases/1");
        assertThat(first.get("tagName").asText()).isEqualTo("v1.0.0");
        assertThat(first.get("changes").asInt()).isEqualTo(6);

        assertThat(getJson("/api/v1/applications/" + appCode + "/showcase?window=LAST_30_DAYS&repositoryId="
                + repositoryId).at("/totals/releases").asInt()).isEqualTo(1);
        mvc.perform(get("/api/v1/applications/" + appCode + "/showcase?repositoryId=999999999"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/applications/NOPE/showcase")).andExpect(status().isNotFound());
    }

    @Test
    void deletingAnApplicationRemovesItsRepositoriesAndEverythingScannedForThem() throws Exception {
        long applicationId = applications.get(appCode).getId();
        assertThat(jdbc.queryForObject("select count(*) from git_commit where repository_id = ?", Integer.class,
                repositoryId)).isPositive();

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/applications/" + appCode)).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/applications/" + appCode)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/applications/" + appCode + "/showcase")).andExpect(status().isNotFound());
        for (String table : java.util.List.of("git_commit", "commit_file", "engineering_effort", "git_ref",
                "repository_scan", "component", "hotspot")) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where repository_id = ?",
                    Integer.class, repositoryId)).as(table).isZero();
        }
        assertThat(jdbc.queryForObject("select count(*) from repository where application_id = ?",
                Integer.class, applicationId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_event where action = 'APPLICATION_DELETED'"
                + " and entity_id = ?", Integer.class, String.valueOf(applicationId))).as("the deletion is audited").isEqualTo(1);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/applications/" + appCode)).andExpect(status().isNotFound());
    }

    @Test
    void theShowcaseCombinesEveryRepositoryOfTheApplicationAndLeavesOutRemovedOnes(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path second) throws Exception {
        try (TestGitRepository other = TestGitRepository.init(second)) {
            other.at(daysAgo(20)).write("api/Orders.java", "class Orders {\n}\n")
                    .commit("Add orders api", "Erin", "erin@example.com");
            other.at(daysAgo(8)).write("api/Orders.java", "class Orders {\n  int a;\n}\n")
                    .commit("Implement order search", "Erin", "erin@example.com");
        }
        long otherId = repositories.register(appCode, "orders", second.toString(), null, "main").getId();
        scans.requestScan(otherId, ScanType.FULL);
        String url = "/api/v1/applications/" + appCode + "/showcase?window=LAST_90_DAYS";
        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(60))
                .until(() -> getJson(url).at("/totals/changes").asInt() == 14);

        JsonNode both = getJson(url);
        assertThat(both.get("repositories")).hasSize(2);
        assertThat(both.at("/totals/contributors").asInt()).as("Erin joins Alice, Bob and Carol").isEqualTo(4);
        assertThat(both.get("deployments").findValuesAsString("repositoryName")).contains("orders");

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/repositories/" + otherId)).andExpect(status().isOk());
        JsonNode one = getJson(url);
        assertThat(one.get("repositories")).hasSize(1);
        assertThat(one.at("/totals/changes").asInt()).isEqualTo(12);
        assertThat(one.at("/totals/contributors").asInt()).isEqualTo(3);
        mvc.perform(get(url + "&repositoryId=" + otherId)).andExpect(status().isNotFound());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/repositories/" + otherId + "/restore")).andExpect(status().isOk());
        assertThat(getJson(url).at("/totals/changes").asInt()).as("history is kept, no new scan needed")
                .isEqualTo(14);
    }

    @Test
    void showcaseCountsABranchMergedIntoMainOnceUnderItsPullRequestTitle() throws Exception {
        String search = "src/orders/Search.java";
        git.createBranch("feature/order-search");
        git.at(Instant.now().minus(5, ChronoUnit.HOURS)).write(search, "class Search {\n}\n")
                .commit("Implement order search", "Dave", "dave@example.com");
        git.write(search, "class Search {\n  int a;\n}\n")
                .commit("Implement search filters", "Dave", "dave@example.com");
        git.write(search, "class Search {\n  int a;\n  int b;\n}\n")
                .commit("Fix search paging bug", "Carol", "carol@example.com");
        git.checkout("main");
        git.at(Instant.now().minus(1, ChronoUnit.HOURS)).merge("feature/order-search",
                "Merge pull request #7 from team/feature/order-search\n\nOrder search for support agents", "Alice",
                "alice@example.com");
        scanAndWaitForIntelligence(ScanType.INCREMENTAL);

        JsonNode showcase = getJson("/api/v1/applications/" + appCode + "/showcase?window=LAST_90_DAYS");

        assertThat(showcase.at("/totals/changes").asInt()).as("three branch commits, one merged change")
                .isEqualTo(13);
        assertThat(showcase.at("/totals/contributors").asInt()).as("Dave joins Alice, Bob and Carol").isEqualTo(4);
        assertThat(showcase.at("/repositories/0/changes").asInt()).isEqualTo(14);
        JsonNode features = find(showcase.get("themes"), "key", "NEW_CAPABILITIES");
        List<String> highlights = new ArrayList<>();
        features.get("highlights").forEach(item -> highlights.add(item.asText()));
        assertThat(highlights).as("the merge is named by its pull request, not by its commits")
                .contains("Order search for support agents")
                .doesNotContain("Implement order search", "Implement search filters", "Fix search paging bug");

        JsonNode deployment = showcase.at("/deployments/0");
        assertThat(deployment.get("title").asText()).isEqualTo("Order search for support agents");
        assertThat(deployment.at("/groups/0/key").asText()).isEqualTo("NEW_CAPABILITIES");
        List<String> delivered = new ArrayList<>();
        deployment.at("/groups/0/changes").forEach(item -> delivered.add(item.asText()));
        assertThat(delivered).as("what the deployment changed comes from the commits it brought in, by theme")
                .containsExactly("Implement order search", "Implement search filters");
        assertThat(deployment.at("/groups/0/benefit").asText())
                .startsWith("With “Implement order search” and “Implement search filters”, this deployment ");
        assertThat(deployment.at("/groups/1/key").asText()).isEqualTo("QUALITY");
        assertThat(deployment.at("/groups/1/changes/0").asText()).isEqualTo("Fix search paging bug");
        assertThat(deployment.get("areas")).isNotEmpty();
        assertThat(deployment.get("release").isNull()).as("no release tagged since").isTrue();
        assertThat(deployment.get("tags")).isEmpty();
    }

    private void scanAndWaitForIntelligence(ScanType type) {
        long scanId = scans.requestScan(repositoryId, type).getId();
        // Hotspots are the last thing stored after a scan, once every commit is categorized.
        await().atMost(Duration.ofSeconds(90)).pollInterval(Duration.ofMillis(50)).until(() ->
                scans.get(scanId).getStatus() == ScanStatus.COMPLETED && jdbc.queryForObject(
                        "select count(*) from hotspot where scan_id = ?", Integer.class, scanId) > 0);
    }

    private static JsonNode find(JsonNode array, String field, String value) {
        for (JsonNode node : array) {
            if (node.get(field).asText().equals(value)) {
                return node;
            }
        }
        throw new AssertionError("No entry with " + field + "=" + value);
    }

    private static Instant daysAgo(int days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    private JsonNode getJson(String url) throws Exception {
        return json.readTree(mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }
}
