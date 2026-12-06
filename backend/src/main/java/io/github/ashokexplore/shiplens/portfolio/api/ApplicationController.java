package io.github.ashokexplore.shiplens.portfolio.api;

import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.ApplicationResponse;
import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.RegisterApplicationRequest;
import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.RegisterRepositoryRequest;
import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.RepositoryResponse;
import io.github.ashokexplore.shiplens.portfolio.api.ApplicationDtos.UpdateApplicationRequest;
import io.github.ashokexplore.shiplens.portfolio.application.ApplicationService;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.api.PageResponse;
import io.github.ashokexplore.shiplens.shared.api.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/applications")
@Tag(name = "Applications")
public class ApplicationController {

    private final ApplicationService applications;
    private final RepositoryRegistrationService repositories;

    public ApplicationController(ApplicationService applications,
            RepositoryRegistrationService repositories) {
        this.applications = applications;
        this.repositories = repositories;
    }

    @PostMapping
    @Operation(summary = "Register an application")
    public ResponseEntity<ApplicationResponse> register(@Valid @RequestBody RegisterApplicationRequest request) {
        Application created = applications.register(request.appCode(), request.name(),
                request.businessArea(), request.description());
        return ResponseEntity.created(URI.create("/api/v1/applications/" + created.getAppCode()))
                .body(ApplicationResponse.from(created));
    }

    @GetMapping
    @Operation(summary = "List applications, optionally searching by ID or name")
    public PageResponse<ApplicationResponse> search(@RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(applications.search(search, Paging.of(page, size, Sort.by("appCode"))),
                ApplicationResponse::from);
    }

    @GetMapping("/{appCode}")
    @Operation(summary = "Get one application by its Application ID")
    public ApplicationResponse get(@PathVariable String appCode) {
        return ApplicationResponse.from(applications.get(appCode));
    }

    @PutMapping("/{appCode}")
    @Operation(summary = "Update an application; 'version' must match the copy that was loaded")
    public ApplicationResponse update(@PathVariable String appCode,
            @Valid @RequestBody UpdateApplicationRequest request) {
        return ApplicationResponse.from(applications.update(appCode, request.name(),
                request.businessArea(), request.description(), request.active(), request.version()));
    }

    @DeleteMapping("/{appCode}")
    @Operation(summary = "Delete an application with its repositories and everything scanned for them")
    public ResponseEntity<Void> delete(@PathVariable String appCode) {
        applications.delete(appCode);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{appCode}/repositories")
    @Operation(summary = "Register a repository under an application: a local clone (localPath), or, with"
            + " no localPath, a repository on an allowed host by its link (remoteUrl)")
    public ResponseEntity<RepositoryResponse> registerRepository(@PathVariable String appCode,
            @Valid @RequestBody RegisterRepositoryRequest request) {
        boolean byLink = (request.localPath() == null || request.localPath().isBlank())
                && request.remoteUrl() != null && !request.remoteUrl().isBlank();
        CodeRepository created = byLink
                ? repositories.registerRemote(appCode, request.name(), request.remoteUrl(), request.branchName())
                : repositories.register(appCode, request.name(), request.localPath(), request.remoteUrl(),
                        request.branchName());
        return ResponseEntity.created(URI.create("/api/v1/repositories/" + created.getId()))
                .body(RepositoryResponse.from(created));
    }

    @GetMapping("/{appCode}/repositories")
    @Operation(summary = "List the repositories of an application")
    public List<RepositoryResponse> listRepositories(@PathVariable String appCode) {
        return repositories.listForApplication(appCode).stream().map(RepositoryResponse::from).toList();
    }
}
