package in.udyamnavigator.core.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "session_facts")
public class SessionFactEntity {
    @EmbeddedId
    private SessionFactId id;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fact_value_json", columnDefinition = "jsonb")
    private String factValueJson;

    @Column(nullable = false, length = 16)
    private String source;

    @Column(nullable = false)
    private double confidence;

    @Column(nullable = false)
    private boolean confirmed;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SessionFactEntity() {}

    public SessionFactEntity(
            UUID sessionId,
            String factKey,
            String factValueJson,
            String source,
            double confidence,
            boolean confirmed,
            Instant updatedAt
    ) {
        this.id = new SessionFactId(sessionId, factKey);
        this.factValueJson = factValueJson;
        this.source = source;
        this.confidence = confidence;
        this.confirmed = confirmed;
        this.updatedAt = updatedAt;
    }

    public SessionFactId getId() { return id; }
    public String getFactKey() { return id.getFactKey(); }
    public String getFactValueJson() { return factValueJson; }
    public void setFactValueJson(String factValueJson) { this.factValueJson = factValueJson; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public double getConfidence() { return confidence; }
    public void setConfidence(double confidence) { this.confidence = confidence; }
    public boolean isConfirmed() { return confirmed; }
    public void setConfirmed(boolean confirmed) { this.confirmed = confirmed; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
