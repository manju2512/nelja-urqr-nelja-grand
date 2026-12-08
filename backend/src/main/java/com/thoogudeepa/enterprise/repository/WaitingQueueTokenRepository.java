package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.WaitingQueueToken;
import com.thoogudeepa.enterprise.domain.enums.QueueStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WaitingQueueTokenRepository extends JpaRepository<WaitingQueueToken, String> {
    List<WaitingQueueToken> findByStatusInOrderByCreatedAtAsc(List<QueueStatus> statuses);
}
