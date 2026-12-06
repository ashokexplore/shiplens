package io.github.ashokexplore.shiplens.portfolio.application;

import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.portfolio.persistence.CodeRepositoryJpaRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.ConflictException;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import io.github.ashokexplore.shiplens.shared.error.StaleVersionException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use cases for registering and maintaining the repositories of an application (FR1). */
@Service
@Transactional
public class RepositoryRegistrationService {

    static final String ENTITY_TYPE = "Repository";

    /** Conservative subset of Git's ref-name rules: no "..", "//", "@{", backslash or control characters. */
    private static final Pattern BRANCH_NAME =
            Pattern.compile("^(?![/.-])(?!.*(\\.\\.|//|@\\{|\\.lock$))[A-Za-z0-9._/+-]{1,255}(?<![/.])$");
    private static final Pattern SCP_STYLE_URL = Pattern.compile("^[A-Za-z0-9._-]+@[A-Za-z0-9.-]+:[^\\s]+$");
    private static final Set<String> URL_SCHEMES = Set.of("https", "http", "ssh", "git");

    private final ApplicationService applications;
    private final CodeRepositoryJpaRepository repositories;
    private final RepositoryPathValidator pathValidator;
    private final RemoteRepositoryPolicy remotePolicy;
    private final AuditTrail auditTrail;

    public RepositoryRegistrationService(ApplicationService applications,
            CodeRepositoryJpaRepository repositories, RepositoryPathValidator pathValidator,
            RemoteRepositoryPolicy remotePolicy, AuditTrail auditTrail) {
        this.applications = applications;
        this.repositories = repositories;
        this.pathValidator = pathValidator;
        this.remotePolicy = remotePolicy;
        this.auditTrail = auditTrail;
    }

    /**
     * Registers a repository by its link on an allowed host. Nothing is fetched yet: the first
     * scan fetches its history into a folder ShipLens names itself.
     */
    public CodeRepository registerRemote(String appCode, String name, String link, String branchName) {
        Application application = applications.get(appCode);
        RemoteRepositoryPolicy.Remote remote = remotePolicy.check(link);
        String branch = validBranch(branchName);
        repositories.findByApplicationIdAndRemoteTrueAndRemoteUrlAndBranchName(application.getId(), remote.url(),
                branch).ifPresent(existing -> {
                    throw new ConflictException(
                            "This repository link and branch are already registered for the application.");
                });

        CodeRepository repository = new CodeRepository(application,
                name == null || name.isBlank() ? remote.name() : name.strip(),
                remotePolicy.newCopyFolder().toString(), branch);
        repository.setRemoteUrl(remote.url());
        repository.setRemote(true);
        CodeRepository saved = repositories.saveAndFlush(repository);
        auditTrail.record("REPOSITORY_REGISTERED", ENTITY_TYPE, saved.getId(),
                Map.of("appCode", application.getAppCode(), "remoteUrl", saved.getRemoteUrl(),
                        "branchName", saved.getBranchName()));
        return saved;
    }

    public CodeRepository register(String appCode, String name, String localPath, String remoteUrl,
            String branchName) {
        Application application = applications.get(appCode);
        Path canonical = pathValidator.validate(localPath);
        String branch = validBranch(branchName);
        ensureUnique(application.getId(), canonical.toString(), branch, null);

        CodeRepository repository = new CodeRepository(application, displayName(name, canonical),
                canonical.toString(), branch);
        repository.setRemoteUrl(validRemoteUrl(remoteUrl));
        CodeRepository saved = repositories.saveAndFlush(repository);
        auditTrail.record("REPOSITORY_REGISTERED", ENTITY_TYPE, saved.getId(),
                Map.of("appCode", application.getAppCode(), "localPath", saved.getLocalPath(),
                        "branchName", saved.getBranchName()));
        return saved;
    }

    @Transactional(readOnly = true)
    public List<CodeRepository> listForApplication(String appCode) {
        return repositories.findByApplicationIdOrderByNameAsc(applications.get(appCode).getId());
    }

    @Transactional(readOnly = true)
    public CodeRepository get(long repositoryId) {
        return repositories.findWithApplicationById(repositoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found."));
    }

    public CodeRepository update(long repositoryId, String name, String localPath, String remoteUrl,
            String branchName, boolean active, long expectedVersion) {
        CodeRepository repository = get(repositoryId);
        if (repository.getVersion() != expectedVersion) {
            throw new StaleVersionException("Repository was changed since it was loaded.");
        }
        if (repository.isRemote()) {
            throw new InvalidRequestException(
                    "A repository registered by its link cannot be edited. Remove it and add it again.");
        }
        Path canonical = pathValidator.validate(localPath);
        String branch = validBranch(branchName);
        ensureUnique(repository.getApplication().getId(), canonical.toString(), branch, repository.getId());

        boolean sourceChanged = !canonical.toString().equals(repository.getLocalPath())
                || !branch.equals(repository.getBranchName());
        repository.setName(displayName(name, canonical));
        repository.setLocalPath(canonical.toString());
        repository.setBranchName(branch);
        repository.setRemoteUrl(validRemoteUrl(remoteUrl));
        repository.setActive(active);
        if (sourceChanged) {
            // Stored history belongs to the old path/branch: drop the baseline so the next
            // scan rebuilds from scratch instead of appending to unrelated commits.
            repository.setLastScannedCommitSha(null);
        }
        CodeRepository saved = repositories.saveAndFlush(repository);
        auditTrail.record("REPOSITORY_UPDATED", ENTITY_TYPE, saved.getId(),
                Map.of("localPath", saved.getLocalPath(), "branchName", saved.getBranchName(),
                        "active", saved.isActive(), "sourceChanged", sourceChanged));
        return saved;
    }

    /**
     * Removes a repository from its application, or adds it back. Its scanned history is kept,
     * so adding it back needs no new scan; while removed it is left out of every dashboard and
     * cannot be scanned. The folder is not checked: a repository can be removed after its folder
     * has gone.
     */
    public CodeRepository setActive(long repositoryId, boolean active) {
        CodeRepository repository = get(repositoryId);
        if (repository.isActive() == active) {
            return repository;
        }
        repository.setActive(active);
        CodeRepository saved = repositories.saveAndFlush(repository);
        auditTrail.record(active ? "REPOSITORY_RESTORED" : "REPOSITORY_REMOVED", ENTITY_TYPE, saved.getId(),
                Map.of("appCode", saved.getApplication().getAppCode(), "localPath", saved.getLocalPath()));
        return saved;
    }

    private void ensureUnique(Long applicationId, String path, String branch, Long selfId) {
        repositories.findByApplicationIdAndLocalPathAndBranchName(applicationId, path, branch)
                .filter(existing -> !existing.getId().equals(selfId))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            "This repository path and branch are already registered for the application.");
                });
    }

    private static String displayName(String name, Path canonical) {
        if (name != null && !name.isBlank()) {
            return name.strip();
        }
        Path folder = canonical.getFileName();
        return folder == null ? canonical.toString() : folder.toString();
    }

    private static String validBranch(String branchName) {
        String branch = branchName == null || branchName.isBlank() ? "main" : branchName.strip();
        if (!BRANCH_NAME.matcher(branch).matches()) {
            throw new InvalidRequestException("Branch name is not a valid Git branch name.");
        }
        return branch;
    }

    /** The URL is display-only in Phase 2 (never fetched), but must not carry a secret into the database. */
    private static String validRemoteUrl(String remoteUrl) {
        String url = ApplicationService.blankToNull(remoteUrl);
        if (url == null || SCP_STYLE_URL.matcher(url).matches()) {
            return url;
        }
        try {
            URI uri = new URI(url);
            if (uri.getScheme() == null || uri.getHost() == null
                    || !URL_SCHEMES.contains(uri.getScheme().toLowerCase(java.util.Locale.ROOT))) {
                throw new InvalidRequestException("Repository URL must be an https, ssh or git URL.");
            }
            if (uri.getUserInfo() != null && uri.getUserInfo().contains(":")) {
                throw new InvalidRequestException(
                        "Repository URL must not contain a password or token.");
            }
            return url;
        } catch (URISyntaxException e) {
            throw new InvalidRequestException("Repository URL is not a valid URL.");
        }
    }
}
