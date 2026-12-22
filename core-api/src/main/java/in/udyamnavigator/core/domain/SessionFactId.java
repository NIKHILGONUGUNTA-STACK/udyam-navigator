package in.udyamnavigator.core.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class SessionFactId implements Serializable {
    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(name = "fact_key", nullable = false, length = 128)
    private String factKey;

    protected SessionFactId() {}

    public SessionFactId(UUID sessionId, String factKey) {
        this.sessionId = sessionId;
        this.factKey = factKey;
    }

    public UUID getSessionId() { return sessionId; }
    public String getFactKey() { return factKey; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SessionFactId that)) return false;
        return Objects.equals(sessionId, that.sessionId) && Objects.equals(factKey, that.factKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sessionId, factKey);
    }
}
