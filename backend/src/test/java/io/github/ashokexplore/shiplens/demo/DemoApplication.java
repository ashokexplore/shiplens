package io.github.ashokexplore.shiplens.demo;

import io.github.ashokexplore.shiplens.ShipLensApplication;
import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.scanning.application.ScanService;
import io.github.ashokexplore.shiplens.scanning.domain.ScanType;
import io.github.ashokexplore.shiplens.support.TestGitRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Demo mode, for trying ShipLens without installing PostgreSQL: starts a throw-away embedded
 * PostgreSQL, runs the real application against it, and scans a small generated Git repository
 * registered as application SHOP01. Nothing survives a restart. Run with {@code gradle runDemo}.
 *
 * <p>This lives in the test sources on purpose: the embedded database is a test dependency and
 * must never ship in the application.
 */
public final class DemoApplication {

    private static final String[][] PEOPLE = {
            {"Asha Rao", "asha.rao@example.com"}, {"Ben Ortiz", "ben.ortiz@example.com"},
            {"Chen Li", "chen.li@example.com"}, {"Dana Webb", "dana.webb@example.com"}};

    private DemoApplication() {
    }

    public static void main(String[] args) throws Exception {
        EmbeddedPostgres postgres = EmbeddedPostgres.builder().start();
        System.setProperty("spring.datasource.url", postgres.getJdbcUrl("postgres", "postgres"));
        System.setProperty("spring.datasource.username", "postgres");
        System.setProperty("spring.datasource.password", "");
        ConfigurableApplicationContext context = SpringApplication.run(ShipLensApplication.class, args);

        Path directory = Files.createTempDirectory("shiplens-demo-repo");
        try (TestGitRepository git = TestGitRepository.init(directory)) {
            writeHistory(git);
        }
        context.getBean(ApplicationService.class)
                .register("SHOP01", "Orders Service", "Commerce", "Generated demo application");
        context.getBean(ApplicationService.class)
                .register("PAY002", "Payments Gateway", "Finance", "Registered, with no repository yet");
        long repositoryId = context.getBean(RepositoryRegistrationService.class)
                .register("SHOP01", "orders-service", directory.toString(), null, "main").getId();
        context.getBean(ScanService.class).requestScan(repositoryId, ScanType.FULL);
        System.out.println("ShipLens demo is running at http://127.0.0.1:8080 (application SHOP01)");
    }

    /**
     * About 40 commits over 150 days, some made on main and some merged in as pull requests:
     * a feature-led quarter followed by a month of hardening.
     */
    private static void writeHistory(TestGitRepository git) {
        git.at(daysAgo(150)).write("README.md", "# Orders Service\n")
                .write("build.gradle", "// build\n")
                .write("docs/guide.md", "Guide\n")
                .write("src/orders/Intake.java", body("Intake", 20))
                .write("src/orders/Validation.java", body("Validation", 30))
                .write("src/billing/Invoice.java", body("Invoice", 25))
                .write("src/billing/Tax.java", body("Tax", 15))
                .write("src/legacy/Converter.java", body("Converter", 420))
                .commit("Add initial orders service", PEOPLE[0][0], PEOPLE[0][1]);

        change(git, "140", "src/orders/Intake.java", "Implement order intake screen", 0);
        pullRequest(git, 14, "feature/invoice-export", "Invoice export with totals", 130, 1,
                new String[] {"133", "src/billing/Invoice.java", "Add invoice export", "1"},
                new String[] {"131", "src/billing/Invoice.java", "Implement invoice totals", "1"});
        change(git, "128", "src/orders/Validation.java", "Implement address validation", 2);
        change(git, "121", "src/billing/Tax.java", "Add state tax rules", 1);
        change(git, "117", "docs/guide.md", "Update docs for intake", 3);
        pullRequest(git, 21, "feature/attachment-upload", "Attachment upload for orders", 110, 0,
                new String[] {"113", "src/orders/Intake.java", "Add attachment upload feature", "0"},
                new String[] {"111", "src/orders/IntakeTest.java", "Add tests for intake", "3"});
        change(git, "99", "src/orders/Validation.java", "Refactor validation rules", 2);
        pullRequest(git, 27, "feature/order-search", "Order search for support agents", 86, 2,
                new String[] {"89", "src/orders/Search.java", "Add new order search", "2"},
                new String[] {"88", "src/orders/Search.java", "Optimize order search query", "2"},
                new String[] {"87", "src/orders/Search.java", "Add search filters", "2"});
        change(git, "84", "build.gradle", "Upgrade dependency for CVE-2026-1234", 3);
        change(git, "82", "src/billing/Tax.java", "Fix rounding bug in tax", 1);
        change(git, "70", "src/orders/Intake.java", "Implement duplicate order check", 0);
        pullRequest(git, 33, "feature/refunds", "Refunds, including partial refunds", 62, 1,
                new String[] {"66", "src/billing/Refund.java", "Add refund feature", "1"},
                new String[] {"64", "src/billing/Refund.java", "Implement partial refunds", "1"},
                new String[] {"63", "docs/guide.md", "Update docs for refunds", "3"});
        change(git, "55", "src/billing/Invoice.java", "Add invoice PDF layout", 1);
        change(git, "50", "src/orders/Validation.java", "Cleanup validation helpers", 2);
        git.at(daysAgo(34)).annotatedTag("v1.0.0", "Release 1.0.0");

        pullRequest(git, 41, "fix/intake-stability", "Stabilize order intake", 18, 0,
                new String[] {"29", "src/orders/Intake.java", "Fix null pointer in intake", "0"},
                new String[] {"27", "src/orders/Intake.java", "Fix intake validation bug", "0"},
                new String[] {"23", "src/orders/Intake.java", "Hotfix for intake upload", "0"},
                new String[] {"19", "src/orders/Intake.java", "Fix duplicate order check", "0"});
        change(git, "17", "src/billing/Invoice.java", "Fix invoice total rounding", 1);
        pullRequest(git, 44, "security/upload-library", "Secure file uploads", 14, 3,
                new String[] {"16", "build.gradle", "Fix vulnerability in upload library", "0"},
                new String[] {"15", "src/orders/UploadTest.java", "Add security tests for upload", "3"});
        change(git, "13", "src/orders/Intake.java", "Fix intake date handling", 0);
        change(git, "11", "src/orders/Validation.java", "Fix validation message bug", 0);
        pullRequest(git, 47, "feature/refund-reasons", "Refund reason codes", 8, 1,
                new String[] {"10", "src/billing/Refund.java", "Add refund reason codes", "1"},
                new String[] {"9", "src/billing/RefundReport.java", "Add refund reason report", "1"});
        pullRequest(git, 49, "feature/saved-searches", "Saved searches", 5, 2,
                new String[] {"7", "src/orders/Search.java", "Implement saved searches", "2"},
                new String[] {"6", "src/orders/SearchTest.java", "Add tests for saved searches", "3"});
        git.at(daysAgo(4)).delete("src/legacy/Converter.java")
                .commit("Remove legacy converter", PEOPLE[0][0], PEOPLE[0][1]);
        // A promotion merge: its own name only says which branch went where.
        pullRequest(git, 52, "qa", "QA", 3, 0,
                new String[] {"3", "src/billing/RefundExport.java", "feat(billing): add refund export (#50)", "1"},
                new String[] {"3", "src/billing/RefundExport.java", "SHOP-204 Implement refund export filters", "1"},
                new String[] {"3", "src/orders/Upload.java", "Fix vulnerability in attachment scanning", "0"},
                new String[] {"3", "src/orders/Search.java", "Optimize saved search query", "2"},
                new String[] {"3", "src/orders/Search.java", "optimize saved search query", "2"},
                new String[] {"3", "docs/guide.md", "Update docs for refund export", "3"},
                new String[] {"3", "build.gradle", "Refactor build configuration", "3"},
                new String[] {"3", "deploy/values.yaml", "Image tag 42665641855", "3"},
                new String[] {"3", "deploy/values.yaml", "Promote image tag 42665641855", "3"},
                new String[] {"3", "deploy/values.yaml", "Image tag 42769992688", "3"},
                new String[] {"3", "Dockerfile", "Dockerfile", "3"});
        git.at(daysAgo(2)).annotatedTag("v1.1.0", "Release 1.1.0");
    }

    /** Work done on a branch and merged into main as one pull request. */
    private static void pullRequest(TestGitRepository git, int number, String branch, String title,
            int mergedDaysAgo, int mergedBy, String[]... steps) {
        git.createBranch(branch);
        for (String[] step : steps) {
            change(git, step);
        }
        git.checkout("main");
        git.at(daysAgo(mergedDaysAgo)).merge(branch,
                "Merge pull request #" + number + " from acme/" + branch + "\n\n" + title,
                PEOPLE[mergedBy][0], PEOPLE[mergedBy][1]);
    }

    private static void change(TestGitRepository git, String days, String path, String message, int person) {
        change(git, new String[] {days, path, message, String.valueOf(person)});
    }

    private static void change(TestGitRepository git, String[] step) {
        int days = Integer.parseInt(step[0]);
        String[] person = PEOPLE[Integer.parseInt(step[3])];
        String name = step[1].substring(step[1].lastIndexOf('/') + 1).replaceAll("\\..*", "");
        git.at(daysAgo(days)).write(step[1], body(name, 10 + days % 23)).commit(step[2], person[0], person[1]);
    }

    private static String body(String name, int lines) {
        return "// " + name + "\n" + "line of code\n".repeat(lines);
    }

    private static Instant daysAgo(int days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }
}
