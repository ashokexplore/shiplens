package io.github.ashokexplore.shiplens.scanning.infrastructure.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

/** The sign-on window itself needs a person; what is checked here is everything around it. */
class GitCredentialManagerSignOnTest {

    @Test
    void readsTheSecretFromTheHelpersAnswer() {
        String answer = "protocol=https\r\nhost=github.com\r\nusername=someone\r\npassword=gho_exampleValue123\r\n";

        assertThat(GitCredentialManagerSignOn.secret(answer)).contains("gho_exampleValue123");
    }

    @Test
    void anAnswerWithoutASecretMeansNoSignIn() {
        assertThat(GitCredentialManagerSignOn.secret("")).isEmpty();
        assertThat(GitCredentialManagerSignOn.secret("protocol=https\nhost=github.com\n")).isEmpty();
        assertThat(GitCredentialManagerSignOn.secret("protocol=https\npassword=\n")).isEmpty();
    }

    @Test
    void aHostThatCouldCarryExtraInputNeverReachesTheHelper() {
        GitCredentialManagerSignOn signOn = new GitCredentialManagerSignOn();

        assertThatThrownBy(() -> signOn.signIn("github.com\nhost=evil.example"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> signOn.signIn("-c")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> signOn.signIn("")).isInstanceOf(InvalidRequestException.class);
    }
}
