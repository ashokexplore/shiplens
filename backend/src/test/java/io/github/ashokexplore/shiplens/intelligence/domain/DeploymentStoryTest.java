package io.github.ashokexplore.shiplens.intelligence.domain;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ashokexplore.shiplens.intelligence.domain.DeploymentStory.Change;
import io.github.ashokexplore.shiplens.intelligence.domain.DeploymentStory.Group;
import io.github.ashokexplore.shiplens.intelligence.domain.DeploymentStory.Story;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What a deployment changed, by theme, and the benefit written from those changes. */
class DeploymentStoryTest {

    @Test
    void aMergeListsEveryChangeOnceUnderItsThemeAndWritesTheBenefitFromThem() {
        Story story = DeploymentStory.of("Order search for support agents", "Merge pull request #7 from team/x", true,
                ValueTheme.NEW_CAPABILITIES,
                List.of(new Change("feat(search): implement order search (#12)", ValueTheme.NEW_CAPABILITIES),
                        new Change("WIP filters", ValueTheme.NEW_CAPABILITIES),
                        new Change("ORD-88 Implement search filters", ValueTheme.NEW_CAPABILITIES),
                        new Change("Implement order search.", ValueTheme.NEW_CAPABILITIES),
                        new Change("Merge branch 'main' into feature/order-search", null),
                        new Change("Upgrade upload library for CVE-2026-1", ValueTheme.SECURITY),
                        new Change("fix: search paging bug", ValueTheme.QUALITY),
                        new Change("Add tests for search", ValueTheme.QUALITY)));

        assertThat(story.title()).isEqualTo("Order search for support agents");
        assertThat(story.groups()).extracting(Group::theme).as("business functionality first")
                .containsExactly(ValueTheme.NEW_CAPABILITIES, ValueTheme.SECURITY, ValueTheme.QUALITY);
        assertThat(story.groups().get(0).changes()).containsExactly("Implement order search",
                "Implement search filters");
        assertThat(story.groups().get(0).benefit()).isEqualTo("With “Implement order search” and “Implement "
                + "search filters”, this deployment " + ValueTheme.NEW_CAPABILITIES.outcome() + ".");
        assertThat(story.groups().get(2).changes()).containsExactly("Search paging bug", "Add tests for search");
        assertThat(story.groups().get(1).benefit()).isEqualTo("With “Upgrade upload library for CVE-2026-1”, "
                + "this deployment " + ValueTheme.SECURITY.outcome() + ".");
    }

    @Test
    void aPromotionMergeIsNamedAfterWhatItCarriesNotAfterItsBranches() {
        List<Change> commits = List.of(new Change("Add refunds", ValueTheme.NEW_CAPABILITIES),
                new Change("Add refund report", ValueTheme.NEW_CAPABILITIES),
                new Change("Add refund reasons", ValueTheme.NEW_CAPABILITIES),
                new Change("Add refund export", ValueTheme.NEW_CAPABILITIES),
                new Change("Add refund audit", ValueTheme.NEW_CAPABILITIES),
                new Change("QA to main", null), new Change("Upgrade TLS settings", ValueTheme.SECURITY),
                new Change("bump version [skip ci]", null));

        Story story = DeploymentStory.of("QA", "Merge pull request #90 from org/QA\n\nQA", true,
                ValueTheme.NEW_CAPABILITIES, commits);

        assertThat(story.title()).isEqualTo("Add refunds and 6 other features");
        assertThat(story.groups().get(0).changes()).hasSize(5);
        assertThat(story.groups().get(0).benefit()).startsWith("With “Add refunds”, “Add refund report”, "
                + "“Add refund reasons” and 2 related features, this deployment ");
        assertThat(story.groups()).extracting(Group::theme).containsExactly(ValueTheme.NEW_CAPABILITIES,
                ValueTheme.OTHER, ValueTheme.SECURITY);
        assertThat(story.groups().get(1).changes()).containsExactly("Bump version");

        assertThat(DeploymentStory.routeOnly("Merge QA into main")).isTrue();
        assertThat(DeploymentStory.routeOnly("Dev -> QA")).isTrue();
        assertThat(DeploymentStory.routeOnly("Release 2.1 to prod")).isTrue();
        assertThat(DeploymentStory.routeOnly("Release notes for orders")).isFalse();
        assertThat(DeploymentStory.of("Qa", null, true, null, List.of()).title()).isEqualTo("Deployment to main");
    }

    @Test
    void pipelineLinesBecomeOneModernizationLineAndBusinessFunctionalityComesFirst() {
        Story story = DeploymentStory.of("QA", null, true, ValueTheme.MODERNIZATION,
                List.of(new Change("Docker", ValueTheme.MODERNIZATION),
                        new Change("Image tag 42665641855", ValueTheme.MODERNIZATION),
                        new Change("Promote image tag 42665641855", ValueTheme.MODERNIZATION),
                        new Change("Image tag 42769992688", ValueTheme.MODERNIZATION),
                        new Change("Dockerfile", null),
                        new Change("Update PA - links each RT5/RT7 to exactly one parent RT1", null),
                        new Change("Nightly run 4291021 passed", ValueTheme.MODERNIZATION),
                        new Change("Nightly run 4291044 passed", ValueTheme.MODERNIZATION),
                        new Change("Fixed EDTR GoLiveDate time issue", ValueTheme.QUALITY)));

        assertThat(story.title()).as("named after its leading business change; pipeline lines are not counted")
                .isEqualTo("Update PA - links each RT5/RT7 to exactly one parent RT1 and 2 other features");
        assertThat(DeploymentStory.of("QA", null, true, null,
                List.of(new Change("Image tag 42665641855", null), new Change("Docker", null))).title())
                .isEqualTo(DeploymentStory.PIPELINE_TITLE);
        assertThat(story.groups()).extracting(Group::theme).containsExactly(ValueTheme.OTHER, ValueTheme.QUALITY,
                ValueTheme.MODERNIZATION);
        assertThat(story.groups().get(0).changes())
                .containsExactly("Update PA - links each RT5/RT7 to exactly one parent RT1");
        assertThat(story.groups().get(2).changes()).as("no image or run numbers, each kind of line once")
                .containsExactly(DeploymentStory.PIPELINE_LINE, "Nightly run passed");
        assertThat(story.groups().get(2).benefit()).doesNotContain("4266");
    }

    @Test
    void aLargeDeploymentIsKeptToFiveHundredWordsWithAClosingLinePerTheme() {
        List<Change> commits = new java.util.ArrayList<>();
        for (int number = 1; number <= 120; number++) {
            commits.add(new Change("Added ORT client configuration screen number " + words(number),
                    ValueTheme.NEW_CAPABILITIES));
            commits.add(new Change("Fixed dashboard filter problem number " + words(number), ValueTheme.QUALITY));
        }
        commits.add(new Change("Update CICD workflow", null));
        commits.add(new Change("Updated github workflows", ValueTheme.MODERNIZATION));

        Story story = DeploymentStory.of("QA", null, true, ValueTheme.NEW_CAPABILITIES, commits);

        int total = story.groups().stream().mapToInt(group -> count(group.benefit())
                + group.changes().stream().mapToInt(DeploymentStoryTest::count).sum()).sum();
        assertThat(total).isLessThanOrEqualTo(DeploymentStory.MAX_WORDS).isGreaterThan(350);
        assertThat(story.title()).as("the title still counts every change")
                .isEqualTo("Added ORT client configuration screen number n1 and 239 other features");
        Group features = story.groups().get(0);
        assertThat(features.changes()).first().isEqualTo("Added ORT client configuration screen number n1");
        assertThat(features.changes()).last().asString().startsWith(DeploymentStory.CLOSING)
                .contains("ORT", "client", "configuration", "screen").doesNotContain("Added");
        assertThat(features.benefit()).contains("and 117 related features");
        assertThat(features.total()).as("the count includes the changes not listed").isEqualTo(120);
        assertThat(story.groups().get(1).changes()).last().asString().startsWith(DeploymentStory.CLOSING);
        assertThat(story.groups().get(2).changes()).as("CI/CD lines are one line")
                .containsExactly(DeploymentStory.BUILD_LINE);
    }

    private static String words(int number) {
        return "n" + number;
    }

    private static int count(String text) {
        return text.strip().split("\\s+").length;
    }

    @Test
    void aSquashMergeListsItsBodyAndADirectCommitListsItself() {
        Story squash = DeploymentStory.of("Add refunds (#33)",
                "Add refunds (#33)\n\n* Add refund feature\n* Implement partial refunds\n* add refund feature\n\n"
                        + "Signed-off-by: A <a@x>",
                false, ValueTheme.NEW_CAPABILITIES, List.of(new Change("Add refunds (#33)", ValueTheme.NEW_CAPABILITIES)));
        assertThat(squash.title()).isEqualTo("Add refunds");
        assertThat(squash.groups()).hasSize(1);
        assertThat(squash.groups().get(0).changes()).containsExactly("Add refund feature",
                "Implement partial refunds");

        Story direct = DeploymentStory.of("Fix rounding bug in tax", "Fix rounding bug in tax", false,
                ValueTheme.QUALITY, List.of(new Change("Fix rounding bug in tax", ValueTheme.QUALITY)));
        assertThat(direct.groups()).singleElement().satisfies(group -> {
            assertThat(group.changes()).containsExactly("Fix rounding bug in tax");
            assertThat(group.benefit()).isEqualTo("With “Fix rounding bug in tax”, this deployment "
                    + ValueTheme.QUALITY.outcome() + ".");
        });
    }
}
