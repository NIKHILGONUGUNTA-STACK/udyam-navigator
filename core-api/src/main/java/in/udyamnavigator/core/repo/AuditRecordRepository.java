package in.udyamnavigator.core.repo;

import in.udyamnavigator.core.domain.AuditRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditRecordRepository extends JpaRepository<AuditRecordEntity, UUID> {
    List<AuditRecordEntity> findBySessionIdOrderByEventTimeAsc(UUID sessionId);
}
