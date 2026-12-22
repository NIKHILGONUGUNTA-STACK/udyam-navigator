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

@Entity
@Immutable
@Table(name = "conversation_messages")
public class ConversationMessageEntity {
    @Id
    private UUID id;

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Column(nullable = false, length = 16, updatable = false)
    private String role;

    @Column(nullable = false, columnDefinition = "text", updatable = false)
    private String text;

    @Column(nullable = false, length = 16, updatable = false)
    private String language;

    @Column(nullable = false, length = 16, updatable = false)
    private String source;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "meta_json", nullable = false, columnDefinition = "jsonb", updatable = false)
    private String metaJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ConversationMessageEntity() {}

    public ConversationMessageEntity(
            UUID id,
            UUID sessionId,
            String role,
            String text,
            String language,
            String source,
            String metaJson,
            Instant createdAt
    ) {
        this.id = id;
        this.sessionId = sessionId;
        this.role = role;
        this.text = text;
        this.language = language;
        this.source = source;
        this.metaJson = metaJson;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getSessionId() { return sessionId; }
    public String getRole() { return role; }
    public String getText() { return text; }
    public String getLanguage() { return language; }
    public String getSource() { return source; }
    public String getMetaJson() { return metaJson; }
    public Instant getCreatedAt() { return createdAt; }
}
