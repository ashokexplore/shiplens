package io.github.ashokexplore.shiplens.shared.audit;

import io.github.ashokexplore.shiplens.shared.domain.AuditEvent;
import io.github.ashokexplore.shiplens.shared.persistence.AuditEventJpaRepository;
import java.time.Instant;
import java.util.Map;
import org.springframework.data.domain.AuditorAware;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Appends to the audit trail. Joins the transaction of the caller, so an action and its audit
 * row commit (or roll back) together.
 */
@Service
public class AuditTrail {

    private final AuditEventJpaRepository events;
    private final AuditorAware<String> auditor;

    public AuditTrail(AuditEventJpaRepository events, AuditorAware<String> auditor) {
        this.events = events;
        this.auditor = auditor;
    }

    /** The account performing the current action. */
    public String currentActor() {
        return auditor.getCurrentAuditor().orElse("system");
    }

    @Transactional
    public void record(String action, String entityType, Object entityId, Map<String, Object> detail) {
        recordAs(currentActor(), action, entityType, entityId, detail);
    }

    /** For background work, where the actor is whoever requested it rather than the running thread. */
    @Transactional
    public void recordAs(String actor, String action, String entityType, Object entityId,
            Map<String, Object> detail) {
        AuditEvent event = new AuditEvent();
        event.setOccurredAt(Instant.now());
        event.setActor(actor);
        event.setAction(action);
        event.setEntityType(entityType);
        event.setEntityId(entityId == null ? null : String.valueOf(entityId));
        event.setDetail(detail);
        events.save(event);
    }
}
