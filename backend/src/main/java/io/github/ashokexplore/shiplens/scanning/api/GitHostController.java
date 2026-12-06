package io.github.ashokexplore.shiplens.scanning.api;

import io.github.ashokexplore.shiplens.scanning.application.GitCredentials;
import io.github.ashokexplore.shiplens.scanning.application.GitCredentials.HostStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in to the hosts repositories may be fetched from. A sign-in goes in and never comes out. */
@RestController
@RequestMapping("/api/v1/git-hosts")
@Tag(name = "Git hosts")
public class GitHostController {

    private final GitCredentials credentials;

    public GitHostController(GitCredentials credentials) {
        this.credentials = credentials;
    }

    /** The token is write-only: it has no getter in any response. */
    public record SignInRequest(@NotBlank @Size(max = 255) String token) {

        @Override
        public String toString() {
            return "SignInRequest[token=***]";
        }
    }

    @GetMapping
    @Operation(summary = "The hosts repositories may be fetched from, and whether a sign-in is held for each")
    public List<HostStatus> hosts() {
        return credentials.hosts();
    }

    @PutMapping("/{host}/sign-in")
    @Operation(summary = "Sign in to a host with an access token; kept in memory until the application stops")
    public HostStatus signIn(@PathVariable String host, @Valid @RequestBody SignInRequest request) {
        return credentials.signIn(host, request.token());
    }

    @PostMapping("/{host}/sign-in/window")
    @Operation(summary = "Sign in through the host's own sign-on window on this computer; answers when the"
            + " user has finished there")
    public HostStatus signInThroughWindow(@PathVariable String host) {
        return credentials.signInThroughWindow(host);
    }

    @DeleteMapping("/{host}/sign-in")
    @Operation(summary = "Sign out of a host: the token is forgotten")
    public HostStatus signOut(@PathVariable String host) {
        return credentials.signOut(host);
    }
}
