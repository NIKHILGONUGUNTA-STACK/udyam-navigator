package in.udyamnavigator.core.repo;

import in.udyamnavigator.core.domain.SessionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SessionRepository extends JpaRepository<SessionEntity, UUID> {}
