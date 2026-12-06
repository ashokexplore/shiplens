package io.github.ashokexplore.shiplens.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Phase 3 end to end: a repository with a known, dated history is scanned, and the effort
 * breakdown, classification evidence, hotspots and components are read back through the API.
 */
class AnalyticsIntegrationTest extends IntegrationTestBase {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final String INTAKE = "src/orders/Intake.java";
    private static final String INVOICE = "src/billing/Invoice.java";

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
        appCode = "ANL" + SEQUENCE.incrementAndGet();
        applications.register(appCode, "Analytics test", "Testing", null);
        git = TestGitRepository.init(directory);

        git.at(daysAgo(100)).write("README.md", "# App\n").write(INTAKE, "class Intake {\n}\n")
                .write(INVOICE, "class Invoice {\n}\n").write("docs/guide.md", "Guide\n")
                .commit("Add initial application", "Alice", "alice@example.com");
        git.at(daysAgo(80)).write(INTAKE, "class Intake {\n  int a;\n}\n")
                .commit("Fix bug in intake", "Alice", "alice@example.com");
        git.at(daysAgo(50)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n}\n")
                .commit("Refactor intake parsing", "Alice", "alice@example.com");
        git.at(daysAgo(20)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n  int c;\n}\n")
                .commit("Fix null pointer in intake", "Bob", "bob@example.com");
        git.at(daysAgo(15)).write(INTAKE, "class Intake {\n  int a;\n  int b;\n  int c;\n  int d;\n}\n")
                .commit("Fixed intake validation again", "Alice", "alice@example.com");
        git.at(daysAgo(10)).write(INVOICE, "class Invoice {\n  int total;\n}\n")
                .commit("Update invoice totals", "Bob", "bob@example.com");
        git.at(daysAgo(5)).write("build.gradle", "// build\n")
                .commit("Upgrade dependency for CVE-2026-1234", "Alice", "alice@example.com");
        git.createBranch("feature");
        git.at(daysAgo(4)).write("src/orders/Export.java", "class Export {\n}\n")
                .commit("Implement order export", "Carol", "carol@example.com");
        git.checkout("main");
        git.at(daysAgo(3)).merge("feature", "Merge branch 'feature'");

        repositoryId = repositories.register(appCode, null, directory.toString(), null, "main").getId();
        scanAndWaitForAnalytics();
    }

    @AfterEach
    void closeRepository() {
        git.close();
    }

    @Test
    void effortBreakdownFollowsTheRequestedWindow() throws Exception {
        JsonNode last30 = getJson("/api/v1/applications/" + appCode + "/effort?window=LAST_30_DAYS");
        assertThat(last30.at("/window/type").asText()).isEqualTo("LAST_30_DAYS");
        assertThat(last30.at("/window/end").asText()).isEqualTo(LocalDate.now(ZoneOffset.UTC).toString());
        assertThat(last30.get("classifiedCommits").asInt()).isEqualTo(5);
        assertThat(last30.get("unclassifiedCommits").asInt()).isZero();
        assertThat(last30.get("mergeCommits").asInt()).isEqualTo(1);
        assertThat(last30.get("categories")).hasSize(10);
        assertThat(last30.at("/categories/0/category").asText()).isEqualTo("BUG_FIX");
        assertThat(commits(last30)).containsEntry("BUG_FIX", 2).containsEntry("FEATURE", 1)
                .containsEntry("SECURITY", 1).containsEntry("UNCATEGORIZED", 1).containsEntry("TECHNICAL_DEBT", 0);
        assertThat(last30.at("/categories/0/percentage").asDouble()).isEqualTo(40.0);

        // No parameters means the default window, the last 90 days.
        JsonNode byDefault = getJson("/api/v1/applications/" + appCode + "/effort");
        assertThat(byDefault.at("/window/type").asText()).isEqualTo("LAST_90_DAYS");
        assertThat(commits(byDefault)).containsEntry("BUG_FIX", 3).containsEntry("TECHNICAL_DEBT", 1)
                .containsEntry("FEATURE", 1);

        JsonNode last365 = getJson("/api/v1/applications/" + appCode + "/effort?window=LAST_365_DAYS&repositoryId="
                + repositoryId);
        assertThat(last365.get("classifiedCommits").asInt()).isEqualTo(8);
        assertThat(commits(last365)).containsEntry("FEATURE", 2).containsEntry("BUG_FIX", 3);

        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(80);
        JsonNode custom = getJson("/api/v1/applications/" + appCode + "/effort?window=CUSTOM&from=" + day
                + "&to=" + day);
        assertThat(custom.get("classifiedCommits").asInt()).isEqualTo(1);
        assertThat(commits(custom)).containsEntry("BUG_FIX", 1);
    }

    @Test
    void everyClassificationNamesItsRuleAndKeyword() throws Exception {
        JsonNode security = getJson("/api/v1/applications/" + appCode
                + "/effort/commits?category=SECURITY&window=LAST_30_DAYS");
        assertThat(security).hasSize(1);
        assertThat(security.at("/0/subject").asText()).isEqualTo("Upgrade dependency for CVE-2026-1234");
        assertThat(security.at("/0/ruleName").asText()).isEqualTo("Security");
        assertThat(security.at("/0/matchedKeyword").asText()).isEqualTo("dependency");
        assertThat(security.at("/0/authorName").asText()).isEqualTo("Alice");

        JsonNode all = getJson("/api/v1/applications/" + appCode + "/effort/commits?window=LAST_365_DAYS&size=50");
        assertThat(all).hasSize(8);
        assertThat(all.at("/0/subject").asText()).as("newest first").isEqualTo("Implement order export");
        assertThat(StreamSupport.stream(all.spliterator(), false).map(c -> c.get("subject").asText()))
                .as("merge commits are not classified").doesNotContain("Merge branch 'feature'");
    }

    @Test
    void windowParametersAreValidated() throws Exception {
        String url = "/api/v1/applications/" + appCode + "/effort";
        mvc.perform(get(url).param("window", "CUSTOM")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("both 'from' and 'to'")));
        mvc.perform(get(url).param("window", "CUSTOM").param("from", "2026-05-02").param("to", "2026-05-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(url).param("window", "LAST_30_DAYS").param("from", "2026-05-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(url).param("window", "LAST_45_DAYS")).andExpect(status().isBadRequest());
        mvc.perform(get(url).param("window", "CUSTOM").param("from", "not-a-date").param("to", "2026-05-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/applications/NO-SUCH-APP/effort")).andExpect(status().isNotFound());
        mvc.perform(get(url).param("repositoryId", "999999999")).andExpect(status().isNotFound());
    }

    @Test
    void hotspotsRankFilesFoldersAndComponents() throws Exception {
        String url = "/api/v1/repositories/" + repositoryId + "/hotspots?window=LAST_365_DAYS";

        JsonNode files = getJson(url + "&targetType=FILE&hotspotType=MOST_CHANGED").get("hotspots");
        assertThat(files).hasSize(2);
        assertThat(files.at("/0/targetPath").asText()).isEqualTo(INTAKE);
        assertThat(files.at("/0/rankPosition").asInt()).isEqualTo(1);
        assertThat(files.at("/0/modificationCount").asInt()).isEqualTo(5);
        assertThat(files.at("/0/distinctContributors").asInt()).isEqualTo(2);
        assertThat(files.at("/0/reworkCount").asInt()).isEqualTo(1);
        assertThat(files.at("/0/score").asDouble()).isEqualTo(100.0);
        assertThat(files.at("/1/targetPath").asText()).isEqualTo(INVOICE);
        assertThat(files.at("/1/score").asDouble()).isEqualTo(40.0);

        JsonNode rework = getJson(url + "&targetType=FILE&hotspotType=REWORK").get("hotspots");
        assertThat(rework).hasSize(1);
        assertThat(rework.at("/0/targetPath").asText()).isEqualTo(INTAKE);

        JsonNode longTerm = getJson(url + "&targetType=FILE&hotspotType=LONG_TERM").get("hotspots");
        assertThat(longTerm).hasSize(1);
        assertThat(longTerm.at("/0/activeMonths").asInt()).isGreaterThanOrEqualTo(3);

        JsonNode folders = getJson(url + "&targetType=FOLDER&hotspotType=MOST_CHANGED").get("hotspots");
        assertThat(folders.at("/0/targetPath").asText()).isEqualTo("src/orders");
        assertThat(folders.at("/0/modificationCount").asInt()).isEqualTo(6);

        // Only the last 30 days: the older intake changes fall out of the window.
        JsonNode recent = getJson("/api/v1/repositories/" + repositoryId
                + "/hotspots?window=LAST_30_DAYS&targetType=FILE&hotspotType=MOST_CHANGED").get("hotspots");
        assertThat(recent).hasSize(1);
        assertThat(recent.at("/0/modificationCount").asInt()).isEqualTo(2);

        mvc.perform(get("/api/v1/repositories/999999999/hotspots")).andExpect(status().isNotFound());
    }

    @Test
    void componentsAreDetectedAndUserDefinedOnesTakeTheLongestPath() throws Exception {
        String componentsUrl = "/api/v1/repositories/" + repositoryId + "/components";
        JsonNode detected = getJson(componentsUrl);
        assertThat(StreamSupport.stream(detected.spliterator(), false).map(c -> c.get("path").asText()))
                .containsExactly("docs", "src");
        assertThat(detected.at("/0/source").asText()).isEqualTo("AUTO_DETECTED");

        String hotspotsUrl = "/api/v1/repositories/" + repositoryId
                + "/hotspots?window=LAST_365_DAYS&targetType=COMPONENT&hotspotType=MOST_CHANGED";
        JsonNode before = getJson(hotspotsUrl).get("hotspots");
        assertThat(before.at("/0/targetPath").asText()).isEqualTo("src");
        assertThat(before.at("/0/modificationCount").asInt()).isEqualTo(8);

        postJson(componentsUrl, Map.of("name", "Bad", "path", "../outside")).andExpect(status().isBadRequest());
        postJson(componentsUrl, Map.of("name", "Bad", "path", "C:\\Windows")).andExpect(status().isBadRequest());
        JsonNode created = json.readTree(postJson(componentsUrl,
                Map.of("name", "Order Processing", "path", "src/orders/", "componentType", "MODULE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.path").value("src/orders"))
                .andExpect(jsonPath("$.source").value("MANUAL"))
                .andReturn().getResponse().getContentAsString());
        postJson(componentsUrl, Map.of("name", "Again", "path", "src/orders")).andExpect(status().isConflict());

        JsonNode after = getJson(hotspotsUrl).get("hotspots");
        assertThat(after.at("/0/targetPath").asText()).isEqualTo("src/orders");
        assertThat(after.at("/0/modificationCount").asInt()).isEqualTo(6);
        assertThat(after.at("/0/componentId").asLong()).isEqualTo(created.get("id").asLong());
        assertThat(after.at("/1/targetPath").asText()).isEqualTo("src");
        assertThat(after.at("/1/modificationCount").asInt()).isEqualTo(2);

        Map<String, Object> rename = new LinkedHashMap<>();
        rename.put("name", "Orders");
        rename.put("active", false);
        rename.put("version", 7);
        putJson("/api/v1/components/" + created.get("id").asLong(), rename).andExpect(status().isPreconditionFailed());
        rename.put("version", 0);
        putJson("/api/v1/components/" + created.get("id").asLong(), rename).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Orders")).andExpect(jsonPath("$.active").value(false));
        assertThat(getJson(hotspotsUrl).at("/hotspots/0/targetPath").asText())
                .as("inactive components no longer own files").isEqualTo("src");
    }

    @Test
    void hotspotSnapshotsAreStoredPerStandardWindowAndNotDuplicatedBySameDayScans() {
        List<String> windows = jdbc.queryForList(
                "select distinct window_type from hotspot where repository_id = ? order by 1", String.class,
                repositoryId);
        assertThat(windows).containsExactlyInAnyOrder("LAST_30_DAYS", "LAST_60_DAYS", "LAST_90_DAYS",
                "LAST_180_DAYS", "LAST_365_DAYS");
        int stored = hotspotRows();
        assertThat(jdbc.queryForObject("select target_path from hotspot where repository_id = ? and "
                + "window_type = 'LAST_365_DAYS' and target_type = 'FILE' and hotspot_type = 'MOST_CHANGED' "
                + "and rank_position = 1", String.class, repositoryId)).isEqualTo(INTAKE);

        scanAndWaitForAnalytics();

        assertThat(hotspotRows()).isEqualTo(stored);
    }

    @Test
    void rulesCanBeManagedAndReclassificationAppliesThem() throws Exception {
        JsonNode defaults = getJson("/api/v1/rules");
        assertThat(defaults.size()).isGreaterThanOrEqualTo(9);
        assertThat(defaults.at("/0/name").asText()).isEqualTo("Security");
        long securityId = defaults.at("/0/id").asLong();

        postJson("/api/v1/rules", Map.of("name", "No keywords", "category", "FEATURE", "keywords", List.of(),
                "priority", 5)).andExpect(status().isBadRequest());
        postJson("/api/v1/rules", Map.of("name", "Catch all", "category", "UNCATEGORIZED",
                "keywords", List.of("x"), "priority", 5)).andExpect(status().isBadRequest());
        postJson("/api/v1/rules", Map.of("name", "Symbols", "category", "FEATURE", "keywords", List.of("!!!"),
                "priority", 5)).andExpect(status().isBadRequest());
        postJson("/api/v1/rules", Map.of("name", "security", "category", "SECURITY", "keywords", List.of("x"),
                "priority", 5)).andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/rules/" + securityId)).andExpect(status().isConflict());

        JsonNode created = json.readTree(postJson("/api/v1/rules", Map.of("name", "Billing performance " + appCode,
                "category", "PERFORMANCE", "keywords", List.of(" Invoice Totals ", "invoice totals", "ledger"),
                "priority", 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.keywords", hasSize(2)))
                .andExpect(jsonPath("$.keywords[0]").value("invoice totals"))
                .andExpect(jsonPath("$.systemDefault").value(false))
                .andExpect(jsonPath("$.matchTarget").value("COMMIT_MESSAGE"))
                .andReturn().getResponse().getContentAsString());
        long ruleId = created.get("id").asLong();
        try {
            postJson("/api/v1/rules/preview", Map.of("message", "Update invoice totals"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.category").value("PERFORMANCE"))
                    .andExpect(jsonPath("$.ruleId").value(ruleId))
                    .andExpect(jsonPath("$.matchedKeyword").value("invoice totals"));
            postJson("/api/v1/rules/preview", Map.of("message", "Update circle layout"))
                    .andExpect(jsonPath("$.category").value("UNCATEGORIZED"));

            // Changing rules does not rewrite history until a re-classification is requested.
            assertThat(commits(getJson("/api/v1/applications/" + appCode + "/effort?window=LAST_30_DAYS")))
                    .containsEntry("UNCATEGORIZED", 1).containsEntry("PERFORMANCE", 0);
            mvc.perform(post("/api/v1/rules/reclassify")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.commitsClassified").isNumber());
            assertThat(commits(getJson("/api/v1/applications/" + appCode + "/effort?window=LAST_30_DAYS")))
                    .containsEntry("UNCATEGORIZED", 0).containsEntry("PERFORMANCE", 1).containsEntry("BUG_FIX", 2);

            Map<String, Object> update = new LinkedHashMap<>();
            update.put("name", "Billing performance " + appCode);
            update.put("category", "PERFORMANCE");
            update.put("keywords", List.of("ledger"));
            update.put("priority", 5);
            update.put("enabled", false);
            putJson("/api/v1/rules/" + ruleId, update).andExpect(status().isBadRequest());
            update.put("version", 3);
            putJson("/api/v1/rules/" + ruleId, update).andExpect(status().isPreconditionFailed());
            update.put("version", 0);
            putJson("/api/v1/rules/" + ruleId, update).andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.version").value(1));
        } finally {
            mvc.perform(delete("/api/v1/rules/" + ruleId)).andExpect(status().isNoContent());
            mvc.perform(post("/api/v1/rules/reclassify")).andExpect(status().isOk());
        }
        mvc.perform(delete("/api/v1/rules/" + ruleId)).andExpect(status().isNotFound());
        assertThat(commits(getJson("/api/v1/applications/" + appCode + "/effort?window=LAST_30_DAYS")))
                .containsEntry("UNCATEGORIZED", 1).containsEntry("PERFORMANCE", 0);
    }

    private void scanAndWaitForAnalytics() {
        long scanId = scans.requestScan(repositoryId, ScanType.FULL).getId();
        // Analytics run on the scan thread after the scan is marked COMPLETED; the hotspot
        // snapshot is their last step, stamped with the scan that produced it.
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(50)).until(() ->
                scans.get(scanId).getStatus() == ScanStatus.COMPLETED && jdbc.queryForObject(
                        "select count(*) from hotspot where scan_id = ?", Integer.class, scanId) > 0);
    }

    private int hotspotRows() {
        return jdbc.queryForObject("select count(*) from hotspot where repository_id = ?", Integer.class,
                repositoryId);
    }

    private static Instant daysAgo(int days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    private static Map<String, Integer> commits(JsonNode effort) {
        Map<String, Integer> result = new LinkedHashMap<>();
        effort.get("categories").forEach(c -> result.put(c.get("category").asText(), c.get("commits").asInt()));
        return result;
    }

    private JsonNode getJson(String url) throws Exception {
        return json.readTree(mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions postJson(String url, Map<String, ?> body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions putJson(String url, Map<String, ?> body) throws Exception {
        return mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }
}
