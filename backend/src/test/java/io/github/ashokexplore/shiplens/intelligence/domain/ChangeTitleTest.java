package io.github.ashokexplore.shiplens.intelligence.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** How a change merged into the main branch is named. */
class ChangeTitleTest {

    @Test
    void aCommitMadeOnTheBranchKeepsItsSubject() {
        assertThat(ChangeTitle.of("Add order search (#12)", null, false)).isEqualTo("Add order search (#12)");
    }

    @Test
    void aPullRequestMergeUsesTheTitleInItsBody() {
        assertThat(ChangeTitle.of("Merge pull request #7 from team/feature/order-search",
                "Merge pull request #7 from team/feature/order-search\n\nOrder search for support agents\n\nDetails.",
                true)).isEqualTo("Order search for support agents");
        assertThat(ChangeTitle.of("Merged in feature/refunds (pull request #3)",
                "Merged in feature/refunds (pull request #3)\n\n  Partial refunds  \n", true))
                .isEqualTo("Partial refunds");
    }

    @Test
    void aMergeWithoutATitleIsNamedAfterItsBranch() {
        assertThat(ChangeTitle.of("Merge pull request #7 from team/feature/order-search", null, true))
                .isEqualTo("Order search");
        assertThat(ChangeTitle.of("Merge branch 'feature/saved_searches' into main",
                "Merge branch 'feature/saved_searches' into main\n\n# Conflicts:\n", true))
                .isEqualTo("Saved searches");
        assertThat(ChangeTitle.of("Merge remote-tracking branch 'origin/upload-security'", "", true))
                .isEqualTo("Upload security");
        assertThat(ChangeTitle.of("Merge commit 'abc1234'", null, true)).isEqualTo("Merge commit 'abc1234'");
    }
}
