package io.github.ashokexplore.shiplens.portfolio.api;

import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Request and response shapes of the portfolio API. Entities never cross the API boundary. */
public final class ApplicationDtos {

    private ApplicationDtos() {
    }

    public record RegisterApplicationRequest(
            @NotBlank @Size(max = 50)
            @Pattern(regexp = "\\s*[A-Za-z0-9][A-Za-z0-9_-]*\\s*", message = "must be letters, digits, '-' or '_'")
            String appCode,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 200) String businessArea,
            @Size(max = 4000) String description) {
    }

    public record UpdateApplicationRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 200) String businessArea,
            @Size(max = 4000) String description,
            @NotNull Boolean active,
            @NotNull Long version) {
    }

    public record ApplicationResponse(Long id, String appCode, String name, String businessArea,
            String description, boolean active, long version, Instant createdAt, String createdBy,
            Instant updatedAt, String updatedBy) {

        static ApplicationResponse from(Application application) {
            return new ApplicationResponse(application.getId(), application.getAppCode(),
                    application.getName(), application.getBusinessArea(), application.getDescription(),
                    application.isActive(), application.getVersion(), application.getCreatedAt(),
                    application.getCreatedBy(), application.getUpdatedAt(), application.getUpdatedBy());
        }
    }

    public record RegisterRepositoryRequest(
            @Size(max = 200) String name,
            @Size(max = 1000) String localPath,
            @Size(max = 1000) String remoteUrl,
            @Size(max = 255) String branchName) {
    }

    public record UpdateRepositoryRequest(
            @Size(max = 200) String name,
            @NotBlank @Size(max = 1000) String localPath,
            @Size(max = 1000) String remoteUrl,
            @NotBlank @Size(max = 255) String branchName,
            @NotNull Boolean active,
            @NotNull Long version) {
    }

    public record RepositoryResponse(Long id, String appCode, String name, String localPath,
            String remoteUrl, boolean remote, String branchName, boolean active, String lastScannedCommitSha,
            Instant lastScannedAt, long version, Instant createdAt, String createdBy) {

        static RepositoryResponse from(CodeRepository repository) {
            return new RepositoryResponse(repository.getId(), repository.getApplication().getAppCode(),
                    repository.getName(), repository.getLocalPath(), repository.getRemoteUrl(),
                    repository.isRemote(), repository.getBranchName(), repository.isActive(),
                    repository.getLastScannedCommitSha(), repository.getLastScannedAt(),
                    repository.getVersion(), repository.getCreatedAt(), repository.getCreatedBy());
        }
    }
}
