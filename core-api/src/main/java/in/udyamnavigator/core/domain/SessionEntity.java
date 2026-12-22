package in.udyamnavigator.core.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sessions")
public class SessionEntity {
    @Id
    private UUID id;

    @Column(nullable = false, length = 16)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(name = "workflow_state", nullable = false, length = 32)
    private WorkflowState workflowState;

    @Column(name = "business_label", length = 255)
    private String businessLabel;

    @Column(name = "rules_version", nullable = false, length = 64)
    private String rulesVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "flags_json", nullable = false, columnDefinition = "jsonb")
    private String flagsJson = "{}";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "last_evaluation_json", columnDefinition = "jsonb")
    private String lastEvaluationJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SessionEntity() {}

    public SessionEntity(UUID id, String language, String businessLabel, String rulesVersion, Instant now) {
        this.id = id;
        this.language = language;
        this.workflowState = WorkflowState.STARTED;
        this.businessLabel = businessLabel;
        this.rulesVersion = rulesVersion;
        this.flagsJson = "{}";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public WorkflowState getWorkflowState() { return workflowState; }
    public void setWorkflowState(WorkflowState workflowState) { this.workflowState = workflowState; }
    public String getBusinessLabel() { return businessLabel; }
    public void setBusinessLabel(String businessLabel) { this.businessLabel = businessLabel; }
    public String getRulesVersion() { return rulesVersion; }
    public String getFlagsJson() { return flagsJson; }
    public void setFlagsJson(String flagsJson) { this.flagsJson = flagsJson; }
    public String getLastEvaluationJson() { return lastEvaluationJson; }
    public void setLastEvaluationJson(String lastEvaluationJson) { this.lastEvaluationJson = lastEvaluationJson; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
