package io.github.ashokexplore.shiplens.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ashokexplore.shiplens.portfolio.persistence.CodeRepositoryJpaRepository;
import io.github.ashokexplore.shiplens.scanning.domain.RepositoryScan;
import io.github.ashokexplore.shiplens.scanning.domain.ScanStatus;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.scanning.persistence.RepositoryScanJpaRepository;
import io.github.ashokexplore.shiplens.support.IntegrationTestBase;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Exercises the REST API over HTTP semantics: status codes, problem documents, locations. */
class RegistrationAndScanApiTest extends IntegrationTestBase {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();
    private static final MediaType PROBLEM = MediaType.APPLICATION_PROBLEM_JSON;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private RepositoryScanJpaRepository scans;
    @Autowired
    private CodeRepositoryJpaRepository repositories;

    @Test
    void registersAnApplicationAndRejectsDuplicatesAndBadInput() throws Exception {
        String code = newCode();

        postJson("/api/v1/applications", Map.of("appCode", code.toLowerCase(), "name", "Member Data",
                "businessArea", "Enrollment"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/applications/" + code))
                .andExpect(jsonPath("$.appCode").value(code))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.createdBy").value(not(emptyOrNullString())));

        postJson("/api/v1/applications", Map.of("appCode", code, "name", "Again"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.detail").value("Application ID '" + code + "' is already registered."));

        postJson("/api/v1/applications", Map.of("appCode", "bad code!", "name", ""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.errors", hasSize(2)));

        mvc.perform(get("/api/v1/applications/NO-SUCH-APP"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM));

        mvc.perform(get("/api/v1/applications").param("search", code.toLowerCase()).param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.size").value(100));
    }

    @Test
    void updatesAnApplicationOnlyWithTheCurrentVersion() throws Exception {
        String code = newCode();
        postJson("/api/v1/applications", Map.of("appCode", code, "name", "Before")).andExpect(status().isCreated());

        putJson("/api/v1/applications/" + code, Map.of("name", "After", "active", false, "version", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("After"))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.version").value(1));

        putJson("/api/v1/applications/" + code, Map.of("name", "Stale", "active", true, "version", 0))
                .andExpect(status().isPreconditionFailed())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM));
    }

    @Test
    void registersARepositoryOnlyForAValidLocalGitFolder(@TempDir Path directory) throws Exception {
        String code = newCode();
        postJson("/api/v1/applications", Map.of("appCode", code, "name", "Repo test")).andExpect(status().isCreated());
        Path notGit = Files.createDirectories(directory.resolve("plain"));
        Path repoDir = Files.createDirectories(directory.resolve("my-service"));
        String repositoriesUrl = "/api/v1/applications/" + code + "/repositories";

        try (TestGitRepository git = TestGitRepository.init(repoDir)) {
            git.write("a.txt", "a\n").commit("Add a", "Alice", "alice@example.com");

            postJson(repositoriesUrl, Map.of("localPath", notGit.toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("not a Git working copy")));
            postJson(repositoriesUrl, Map.of("localPath", "relative/path"))
                    .andExpect(status().isBadRequest());
            postJson(repositoriesUrl, Map.of("localPath", "\\\\server\\share\\repo"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("Network paths")));
            postJson(repositoriesUrl, Map.of("localPath", repoDir.toString(),
                    "remoteUrl", "https://someone:s3cret@github.com/org/repo.git"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("must not contain a password")));
            postJson(repositoriesUrl, Map.of("localPath", repoDir.toString(), "branchName", "bad..name"))
                    .andExpect(status().isBadRequest());
            postJson("/api/v1/applications/NO-SUCH-APP/repositories", Map.of("localPath", repoDir.toString()))
                    .andExpect(status().isNotFound());

            String body = postJson(repositoriesUrl, Map.of("localPath", repoDir.toString(),
                    "remoteUrl", "https://github.com/org/my-service.git"))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Location", containsString("/api/v1/repositories/")))
                    .andExpect(jsonPath("$.appCode").value(code))
                    .andExpect(jsonPath("$.name").value("my-service"))
                    .andExpect(jsonPath("$.branchName").value("main"))
                    .andExpect(jsonPath("$.localPath").value(repoDir.toRealPath().toString()))
                    .andReturn().getResponse().getContentAsString();
            long repositoryId = json.readTree(body).get("id").asLong();

            postJson(repositoriesUrl, Map.of("localPath", repoDir.toString()))
                    .andExpect(status().isConflict());

            mvc.perform(get(repositoriesUrl)).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(1)));
            mvc.perform(get("/api/v1/repositories/" + repositoryId)).andExpect(status().isOk());

            Map<String, Object> update = new LinkedHashMap<>();
            update.put("name", "Renamed");
            update.put("localPath", repoDir.toString());
            update.put("branchName", "main");
            update.put("active", true);
            update.put("version", 99);
            putJson("/api/v1/repositories/" + repositoryId, update).andExpect(status().isPreconditionFailed());
            update.put("version", 0);
            putJson("/api/v1/repositories/" + repositoryId, update)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Renamed"));
        }
    }

    @Test
    void startsAScanInTheBackgroundAndReportsItsOutcome(@TempDir Path directory) throws Exception {
        String code = newCode();
        postJson("/api/v1/applications", Map.of("appCode", code, "name", "Scan API")).andExpect(status().isCreated());

        try (TestGitRepository git = TestGitRepository.init(directory)) {
            git.write("a.txt", "a\n").commit("Add a", "Alice", "alice@example.com");
            git.write("b.txt", "b\n").commit("Add b", "Alice", "alice@example.com");
            long repositoryId = json.readTree(postJson("/api/v1/applications/" + code + "/repositories",
                    Map.of("localPath", directory.toString())).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString()).get("id").asLong();
            String scansUrl = "/api/v1/repositories/" + repositoryId + "/scans";

            postJson(scansUrl, Map.of("scanType", "SOMETHING_ELSE")).andExpect(status().isBadRequest());
            postJson(scansUrl, Map.of()).andExpect(status().isBadRequest());
            postJson("/api/v1/repositories/999999999/scans", Map.of("scanType", "FULL"))
                    .andExpect(status().isNotFound());

            String accepted = postJson(scansUrl, Map.of("scanType", "FULL"))
                    .andExpect(status().isAccepted())
                    .andExpect(header().string("Location", containsString("/api/v1/scans/")))
                    .andExpect(jsonPath("$.repositoryId").value(repositoryId))
                    .andExpect(jsonPath("$.scanType").value("FULL"))
                    .andReturn().getResponse().getContentAsString();
            long scanId = json.readTree(accepted).get("id").asLong();

            await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(50))
                    .until(() -> "COMPLETED".equals(scan(scanId).get("status").asText()));
            JsonNode finished = scan(scanId);
            assertThat(finished.get("commitsScanned").asInt()).isEqualTo(2);
            assertThat(finished.get("filesScanned").asInt()).isEqualTo(2);
            assertThat(finished.get("errorMessage").isNull()).isTrue();

            mvc.perform(get(scansUrl))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(scanId));

            // A scan that is still queued blocks a second request for the same repository.
            RepositoryScan queued = scans.save(new RepositoryScan(
                    repositories.findById(repositoryId).orElseThrow(), ScanType.FULL, "tester", Instant.now()));
            try {
                postJson(scansUrl, Map.of("scanType", "INCREMENTAL"))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.detail").value(containsString("already queued or running")));
            } finally {
                queued.setStatus(ScanStatus.CANCELLED);
                scans.save(queued);
            }
        }

        mvc.perform(get("/api/v1/scans/999999999")).andExpect(status().isNotFound());
    }

    @Test
    void registersARepositoryByItsLinkOnlyOnAnAllowedHost() throws Exception {
        String code = newCode();
        postJson("/api/v1/applications", Map.of("appCode", code, "name", "Link test")).andExpect(status().isCreated());
        String repositoriesUrl = "/api/v1/applications/" + code + "/repositories";

        JsonNode created = json.readTree(postJson(repositoriesUrl,
                Map.of("remoteUrl", "https://github.com/acme/orders-service", "branchName", "main"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(created.get("remote").asBoolean()).isTrue();
        assertThat(created.get("name").asText()).isEqualTo("orders-service");
        assertThat(created.get("remoteUrl").asText()).isEqualTo("https://github.com/acme/orders-service.git");
        assertThat(created.get("localPath").asText()).as("a folder ShipLens names itself").contains(".shiplens");

        postJson(repositoriesUrl, Map.of("remoteUrl", "https://github.com/acme/orders-service.git"))
                .andExpect(status().isConflict());
        postJson(repositoriesUrl, Map.of("remoteUrl", "https://example.org/acme/app"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("not set up to connect")));
        postJson(repositoriesUrl, Map.of("remoteUrl", "https://ghp_secret@github.com/acme/app"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("must not contain")));
        postJson(repositoriesUrl, Map.of("name", "nothing given")).andExpect(status().isBadRequest());
    }

    @Test
    void aSignInIsHeldButNeverReturned() throws Exception {
        String token = "ghp_exampleTokenForTheTest0123456789";
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/api/v1/git-hosts").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].host").value("github.com"))
                .andExpect(jsonPath("$[0].windowAvailable").value(true));

        mvc.perform(put("/api/v1/git-hosts/github.com/sign-in").session(session)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("token", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signedIn").value(true))
                .andExpect(content().string(not(containsString(token))));
        mvc.perform(get("/api/v1/git-hosts").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signedIn").value(true))
                .andExpect(content().string(not(containsString(token))));

        putJson("/api/v1/git-hosts/example.org/sign-in", Map.of("token", token)).andExpect(status().isBadRequest());
        putJson("/api/v1/git-hosts/github.com/sign-in", Map.of("token", "has a space"))
                .andExpect(status().isBadRequest());
        putJson("/api/v1/git-hosts/github.com/sign-in", Map.of("token", "")).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/git-hosts/example.org/sign-in/window")).andExpect(status().isBadRequest());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/git-hosts/github.com/sign-in").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.signedIn").value(false));
        mvc.perform(get("/api/v1/git-hosts").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signedIn").value(false));
    }

    @Test
    void oneSessionsSignInIsNeverSeenOrUsedByAnother() throws Exception {
        MockHttpSession mine = new MockHttpSession();
        MockHttpSession theirs = new MockHttpSession();
        mvc.perform(put("/api/v1/git-hosts/github.com/sign-in").session(mine)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("token", "ghp_mineOnly0123456789abcdef"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.signedIn").value(true));

        // Another person, in their own session, is not signed in and cannot sign the first out.
        mvc.perform(get("/api/v1/git-hosts").session(theirs)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signedIn").value(false));
        mvc.perform(get("/api/v1/git-hosts")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signedIn").value(false));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/v1/git-hosts/github.com/sign-in").session(theirs)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/git-hosts").session(mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].signedIn").value(true));
    }

    @Test
    void answersOnlyToItsOwnAddressAndItsOwnPages() throws Exception {
        // A foreign name pointed at this computer (DNS rebinding) reads nothing.
        mvc.perform(get("http://attacker.example/api/v1/applications")).andExpect(status().isForbidden());
        // Another site's page cannot change anything, however it words the request.
        mvc.perform(post("/api/v1/git-hosts/github.com/sign-in/window").header("Origin", "https://attacker.example"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/git-hosts/github.com/sign-in/window").header("Origin", "null"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/git-hosts/github.com/sign-in/window").header("Sec-Fetch-Site", "cross-site"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/applications").header("Origin", "http://localhost:9999")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        // Its own pages can, and every answer tells the browser to keep the pages to themselves.
        mvc.perform(post("/api/v1/applications").header("Origin", "http://localhost")
                .header("Sec-Fetch-Site", "same-origin").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/applications")).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")));
    }

    @Test
    void publishesAnOpenApiDocument() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/v1/applications/{appCode}/repositories")))
                .andExpect(content().string(containsString("/api/v1/repositories/{repositoryId}/scans")));
    }

    private JsonNode scan(long scanId) throws Exception {
        return json.readTree(mvc.perform(get("/api/v1/scans/" + scanId)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions postJson(String url, Map<String, ?> body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions putJson(String url, Map<String, ?> body) throws Exception {
        return mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private static String newCode() {
        return "API-" + SEQUENCE.incrementAndGet();
    }
}
