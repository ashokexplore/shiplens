package io.github.ashokexplore.shiplens.scanning.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.github.ashokexplore.shiplens.portfolio.application.RemoteRepositoryPolicy;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryAccessProperties;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GitCredentialsTest {

    private static final String TOKEN = "ghp_exampleTokenForTheTest0123456789";

    @TempDir
    Path cache;

    private final SignOnWindow window = mock(SignOnWindow.class);

    @Test
    void aDeployedShipLensNeverOpensASignOnWindowAndAsksForATokenInstead() {
        GitCredentials credentials = credentials(new SessionSignIns(), false);

        assertThat(credentials.hosts()).containsExactly(new GitCredentials.HostStatus("github.com", false, false));
        assertThatThrownBy(() -> credentials.signInThroughWindow("github.com"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("access token");
        verify(window, never()).signIn("github.com");
    }

    @Test
    void aScanIsGivenOnlyTheTokenOfTheSessionThatAskedForIt() {
        SessionSignIns mine = new SessionSignIns();
        SessionSignIns theirs = new SessionSignIns();
        credentials(mine, false).signIn("github.com", TOKEN);

        assertThat(credentials(mine, false).tokenForLink("https://github.com/acme/app")).contains(TOKEN);
        assertThat(credentials(theirs, false).tokenForLink("https://github.com/acme/app")).isEmpty();
        // A folder, or a link the policy no longer allows, gets no token at all.
        assertThat(credentials(mine, false).tokenForLink(null)).isEmpty();
        assertThat(credentials(mine, false).tokenForLink("https://example.org/acme/app")).isEmpty();
    }

    private GitCredentials credentials(SessionSignIns signIns, boolean windowAvailable) {
        RemoteRepositoryPolicy policy = new RemoteRepositoryPolicy(
                new RepositoryAccessProperties(List.of(), List.of("github.com"), cache.toString()));
        return new GitCredentials(policy, mock(AuditTrail.class), window, signIns, windowAvailable);
    }
}
