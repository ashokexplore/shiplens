package io.github.ashokexplore.shiplens.portfolio.application;

import io.github.ashokexplore.shiplens.portfolio.domain.Application;
import io.github.ashokexplore.shiplens.portfolio.persistence.ApplicationJpaRepository;
import io.github.ashokexplore.shiplens.portfolio.persistence.ApplicationPurge;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.ConflictException;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import io.github.ashokexplore.shiplens.shared.error.StaleVersionException;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Use cases for registering and maintaining applications (FR1). */
@Service
@Transactional
public class ApplicationService {

    static final String ENTITY_TYPE = "Application";

    private final ApplicationJpaRepository applications;
    private final ApplicationPurge purge;
    private final RemoteRepositoryPolicy remotePolicy;
    private final AuditTrail auditTrail;

    public ApplicationService(ApplicationJpaRepository applications, ApplicationPurge purge,
            RemoteRepositoryPolicy remotePolicy, AuditTrail auditTrail) {
        this.applications = applications;
        this.purge = purge;
        this.remotePolicy = remotePolicy;
        this.auditTrail = auditTrail;
    }

    public Application register(String appCode, String name, String businessArea, String description) {
        Application application = new Application(appCode, name.strip(), blankToNull(businessArea));
        application.setDescription(blankToNull(description));
        if (applications.findByAppCodeIgnoreCase(application.getAppCode()).isPresent()) {
            throw new ConflictException(
                    "Application ID '" + application.getAppCode() + "' is already registered.");
        }
        Application saved = applications.saveAndFlush(application);
        auditTrail.record("APPLICATION_REGISTERED", ENTITY_TYPE, saved.getId(),
                Map.of("appCode", saved.getAppCode(), "name", saved.getName()));
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<Application> search(String search, Pageable pageable) {
        if (search == null || search.isBlank()) {
            return applications.findAll(pageable);
        }
        String term = search.strip();
        return applications.findByAppCodeContainingIgnoreCaseOrNameContainingIgnoreCase(term, term, pageable);
    }

    @Transactional(readOnly = true)
    public Application get(String appCode) {
        return applications.findByAppCodeIgnoreCase(appCode.strip())
                .orElseThrow(() -> new ResourceNotFoundException("Application not found."));
    }

    public Application update(String appCode, String name, String businessArea, String description,
            boolean active, long expectedVersion) {
        Application application = get(appCode);
        if (application.getVersion() != expectedVersion) {
            throw new StaleVersionException("Application was changed since it was loaded.");
        }
        application.setName(name.strip());
        application.setBusinessArea(blankToNull(businessArea));
        application.setDescription(blankToNull(description));
        application.setActive(active);
        Application saved = applications.saveAndFlush(application);
        auditTrail.record("APPLICATION_UPDATED", ENTITY_TYPE, saved.getId(),
                Map.of("appCode", saved.getAppCode(), "active", saved.isActive()));
        return saved;
    }

    /**
     * Deletes an application for good, with its repositories, their scanned history and every
     * analysis made from it. Repositories the user cloned are not touched; history ShipLens
     * fetched itself for this application is deleted. Refused while one of
     * its repositories is being scanned, so a running scan never writes into a deleted application.
     */
    public void delete(String appCode) {
        Application application = get(appCode);
        long id = application.getId();
        if (purge.scanInProgress(id)) {
            throw new ConflictException("A scan of this application is still running. Delete it when the scan"
                    + " has finished.");
        }
        applications.flush();
        java.util.List<String> fetched = purge.fetchedHistoryFolders(id);
        purge.purge(id);
        // History fetched from a host for this application goes with it.
        fetched.forEach(remotePolicy::discard);
        auditTrail.record("APPLICATION_DELETED", ENTITY_TYPE, id,
                Map.of("appCode", application.getAppCode(), "name", application.getName()));
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
