package io.github.ashokexplore.shiplens.portfolio.api;

import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.RepositoryResponse;
import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.UpdateRepositoryRequest;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/repositories")
@Tag(name = "Repositories")
public class RepositoryController {

    private final RepositoryRegistrationService repositories;

    public RepositoryController(RepositoryRegistrationService repositories) {
        this.repositories = repositories;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one repository")
    public RepositoryResponse get(@PathVariable long id) {
        return RepositoryResponse.from(repositories.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a repository; changing path or branch forces the next scan to be full")
    public RepositoryResponse update(@PathVariable long id, @Valid @RequestBody UpdateRepositoryRequest request) {
        return RepositoryResponse.from(repositories.update(id, request.name(), request.localPath(),
                request.remoteUrl(), request.branchName(), request.active(), request.version()));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove a repository from its application; its scanned history is kept")
    public RepositoryResponse remove(@PathVariable long id) {
        return RepositoryResponse.from(repositories.setActive(id, false));
    }

    @PostMapping("/{id}/restore")
    @Operation(summary = "Add a removed repository back to its application")
    public RepositoryResponse restore(@PathVariable long id) {
        return RepositoryResponse.from(repositories.setActive(id, true));
    }
}
