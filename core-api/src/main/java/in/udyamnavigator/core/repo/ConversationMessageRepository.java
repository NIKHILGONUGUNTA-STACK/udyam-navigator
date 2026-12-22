package in.udyamnavigator.core.repo;

import in.udyamnavigator.core.domain.ConversationMessageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessageEntity, UUID> {
    List<ConversationMessageEntity> findBySessionIdOrderByCreatedAtAsc(UUID sessionId);
}
