package in.udyamnavigator.core.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Append-only audit record (Section 0 Rule 9 & Section 5.6). Never mutate after insert.
 */
@Entity
@Immutable
@Table(name = "audit_records")
public class AuditRecordEntity {
    @Id
    private UUID id;

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Column(name = "event_time", nullable = false, updatable = false)
    private Instant eventTime;

    @Column(name = "event_type", nullable = false, length = 64, updatable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "facts_snapshot", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String factsSnapshot;

    @Column(name = "rules_version", nullable = false, length = 64, updatable = false)
    private String rulesVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "rule_ids", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String ruleIds;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sources", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String sources;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "status_changes", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String statusChanges;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "escalations", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String escalations;

    protected AuditRecordEntity() {}

    public AuditRecordEntity(
            UUID id,
            UUID sessionId,
            Instant eventTime,
            String eventType,
            String factsSnapshot,
            String rulesVersion,
            String ruleIds,
            String sources,
            String statusChanges,
            String escalations
    ) {
        this.id = id;
        this.sessionId = sessionId;
        this.eventTime = eventTime;
        this.eventType = eventType;
        this.factsSnapshot = factsSnapshot;
        this.rulesVersion = rulesVersion;
        this.ruleIds = ruleIds;
        this.sources = sources;
        this.statusChanges = statusChanges;
        this.escalations = escalations;
    }

    public UUID getId() { return id; }
    public UUID getSessionId() { return sessionId; }
    public Instant getEventTime() { return eventTime; }
    public String getEventType() { return eventType; }
    public String getFactsSnapshot() { return factsSnapshot; }
    public String getRulesVersion() { return rulesVersion; }
    public String getRuleIds() { return ruleIds; }
    public String getSources() { return sources; }
    public String getStatusChanges() { return statusChanges; }
    public String getEscalations() { return escalations; }
}
