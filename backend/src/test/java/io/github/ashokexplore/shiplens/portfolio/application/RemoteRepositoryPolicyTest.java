package io.github.ashokexplore.shiplens.portfolio.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ashokexplore.shiplens.portfolio.application.RemoteRepositoryPolicy.Remote;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RemoteRepositoryPolicyTest {

    @TempDir
    Path cache;

    @Test
    void acceptsAPlainLinkToAnAllowedHostInOneForm() {
        RemoteRepositoryPolicy policy = policy("github.com", "GitHub.Example.com");

        assertThat(policy.check(" https://github.com/acme/orders-service "))
                .isEqualTo(new Remote("https://github.com/acme/orders-service.git", "github.com", "orders-service"));
        assertThat(policy.check("https://GITHUB.com/acme/orders.service.git/").url())
                .isEqualTo("https://github.com/acme/orders.service.git");
        assertThat(policy.check("https://github.example.com/team/app").host()).isEqualTo("github.example.com");
        assertThat(policy.hosts()).containsExactly("github.com", "github.example.com");
    }

    @Test
    void refusesEverythingElseWithAReason() {
        RemoteRepositoryPolicy policy = policy("github.com");

        refused(policy, null, "required");
        refused(policy, "http://github.com/acme/app", "https://");
        refused(policy, "git@github.com:acme/app.git", "not a valid link");
        refused(policy, "file:///C:/Repos/app", "https://");
        refused(policy, "https://token@github.com/acme/app", "must not contain");
        refused(policy, "https://user:secret@github.com/acme/app", "must not contain");
        refused(policy, "https://gitlab.com/acme/app", "not set up to connect to gitlab.com");
        refused(policy, "https://github.com.evil.example/acme/app", "not set up to connect");
        refused(policy, "https://github.com:8443/acme/app", "must be just");
        refused(policy, "https://github.com/acme/app?ref=main", "must be just");
        refused(policy, "https://github.com/acme", "owner/repository");
        refused(policy, "https://github.com/acme/app/tree/main", "owner/repository");
        refused(policy, "https://github.com/acme/..", "owner/repository");
        refused(policy, "https://github.com/acme/a%2Fb", "owner/repository");
        refused(policy("  "), "https://github.com/acme/app", "not set up to connect");
    }

    @Test
    void keepsFetchedHistoryInsideItsOwnFolderOnly() throws Exception {
        RemoteRepositoryPolicy policy = policy("github.com");
        Path copy = policy.newCopyFolder();
        assertThat(copy.getParent()).isEqualTo(cache.toAbsolutePath().normalize());
        assertThat(policy.copyFolder(copy.toString())).isEqualTo(copy);
        assertThatThrownBy(() -> policy.copyFolder(cache.resolve("..").resolve("elsewhere").toString()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> policy.copyFolder(cache.toString())).isInstanceOf(InvalidRequestException.class);

        Path outside = Files.createTempFile("shiplens-keep", ".txt");
        try {
            Files.createDirectories(copy.resolve(".git"));
            Files.writeString(copy.resolve(".git").resolve("HEAD"), "ref");
            policy.discard(outside.toString());
            policy.discard(copy.toString());
            assertThat(copy).doesNotExist();
            assertThat(outside).as("only folders inside the cache are ever deleted").exists();
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    private RemoteRepositoryPolicy policy(String... hosts) {
        return new RemoteRepositoryPolicy(new RepositoryAccessProperties(List.of(), List.of(hosts), cache.toString()));
    }

    private static void refused(RemoteRepositoryPolicy policy, String link, String reason) {
        assertThatThrownBy(() -> policy.check(link)).as(String.valueOf(link))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining(reason);
    }
}
