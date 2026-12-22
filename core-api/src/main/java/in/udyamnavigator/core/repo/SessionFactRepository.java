package in.udyamnavigator.core.repo;

import in.udyamnavigator.core.domain.SessionFactEntity;
import in.udyamnavigator.core.domain.SessionFactId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SessionFactRepository extends JpaRepository<SessionFactEntity, SessionFactId> {
    List<SessionFactEntity> findByIdSessionIdOrderByIdFactKeyAsc(UUID sessionId);
}
