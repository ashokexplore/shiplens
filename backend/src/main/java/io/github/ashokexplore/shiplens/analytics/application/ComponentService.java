package io.github.ashokexplore.shiplens.analytics.application;

import io.github.ashokexplore.shiplens.analytics.domain.Component;
import io.github.ashokexplore.shiplens.analytics.domain.ComponentSource;
import io.github.ashokexplore.shiplens.analytics.domain.ComponentType;
import io.github.ashokexplore.shiplens.analytics.persistence.ComponentJpaRepository;
import io.github.ashokexplore.shiplens.analytics.persistence.HotspotStore;
import io.github.ashokexplore.shiplens.portfolio.application.RepositoryRegistrationService;
import io.github.ashokexplore.shiplens.portfolio.domain.CodeRepository;
import io.github.ashokexplore.shiplens.shared.audit.AuditTrail;
import io.github.ashokexplore.shiplens.shared.error.ConflictException;
import io.github.ashokexplore.shiplens.shared.error.InvalidRequestException;
import io.github.ashokexplore.shiplens.shared.error.ResourceNotFoundException;
import io.github.ashokexplore.shiplens.shared.error.StaleVersionException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Components give folders a business name ("Order Processing"). Top-level folders are detected
 * automatically; users add their own for deeper paths and may rename or deactivate any of them.
 * A file belongs to the active component with the longest matching path.
 */
@Service
@Transactional
public class ComponentService {

    static final String ENTITY_TYPE = "Component";

    private final ComponentJpaRepository components;
    private final HotspotStore store;
    private final RepositoryRegistrationService repositories;
    private final AuditTrail auditTrail;

    public ComponentService(ComponentJpaRepository components, HotspotStore store,
            RepositoryRegistrationService repositories, AuditTrail auditTrail) {
        this.components = components;
        this.store = store;
        this.repositories = repositories;
        this.auditTrail = auditTrail;
    }

    /** Adds a component for every top-level folder that does not have one yet. */
    public int detect(long repositoryId) {
        CodeRepository repository = repositories.get(repositoryId);
        int created = 0;
        for (String folder : store.topLevelFolders(repositoryId)) {
            if (folder.length() <= 1000 && !components.existsByRepositoryIdAndPath(repositoryId, folder)) {
                components.save(newComponent(repository, folder.length() <= 200 ? folder : folder.substring(0, 200),
                        folder, ComponentType.FOLDER, ComponentSource.AUTO_DETECTED));
                created++;
            }
        }
        return created;
    }

    @Transactional(readOnly = true)
    public List<Component> list(long repositoryId) {
        repositories.get(repositoryId);
        return components.findByRepositoryIdOrderByPathAsc(repositoryId);
    }

    @Transactional(readOnly = true)
    public Component get(long componentId) {
        return components.findById(componentId)
                .orElseThrow(() -> new ResourceNotFoundException("Component not found."));
    }

    public Component create(long repositoryId,String name, String path, ComponentType type) {
        CodeRepository repository = repositories.get(repositoryId);
        String normalised = normalisePath(path);
        if (components.existsByRepositoryIdAndPath(repositoryId, normalised)) {
            throw new ConflictException("A component already exists for this path.");
        }
        Component saved = components.saveAndFlush(newComponent(repository, name.strip(), normalised,
                type == null ? ComponentType.COMPONENT : type, ComponentSource.MANUAL));
        auditTrail.record("COMPONENT_CREATED", ENTITY_TYPE, saved.getId(),
                Map.of("repositoryId", repositoryId, "name", saved.getName(), "path", saved.getPath()));
        return saved;
    }

    /** Renames, re-types or (de)activates a component. Its path is fixed once created. */
    public Component update(long componentId, String name, ComponentType type, boolean active,
            long expectedVersion) {
        Component component = components.findById(componentId)
                .orElseThrow(() -> new ResourceNotFoundException("Component not found."));
        if (component.getVersion() != expectedVersion) {
            throw new StaleVersionException("Component was changed since it was loaded.");
        }
        component.setName(name.strip());
        if (type != null) {
            component.setComponentType(type);
        }
        component.setActive(active);
        Component saved = components.saveAndFlush(component);
        auditTrail.record("COMPONENT_UPDATED", ENTITY_TYPE, saved.getId(),
                Map.of("name", saved.getName(), "active", saved.isActive()));
        return saved;
    }

    private static Component newComponent(CodeRepository repository, String name, String path,
            ComponentType type, ComponentSource source) {
        Component component = new Component();
        component.setRepository(repository);
        component.setName(name);
        component.setPath(path);
        component.setComponentType(type);
        component.setSource(source);
        return component;
    }

    /** Repository-relative folder path with '/' separators; never absolute, never containing "..". */
    private static String normalisePath(String path) {
        String value = path.strip().replace('\\', '/');
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        if (value.isEmpty() || value.startsWith("/") || value.contains(":") || value.contains("//")) {
            throw new InvalidRequestException(
                    "Component path must be a folder path relative to the repository root, for example src/orders.");
        }
        for (String segment : value.split("/")) {
            if (segment.equals("..") || segment.equals(".")) {
                throw new InvalidRequestException("Component path must not contain '.' or '..' segments.");
            }
        }
        return value;
    }
}
