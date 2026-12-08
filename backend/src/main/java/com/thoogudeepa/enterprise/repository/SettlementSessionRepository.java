package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.SettlementSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SettlementSessionRepository extends JpaRepository<SettlementSession, String> {
    List<SettlementSession> findByTableNumber(String tableNumber);
    List<SettlementSession> findBySettledFalse();
    List<SettlementSession> findBySettledTrueOrderByUpdatedAtDesc();
    void deleteByTableNumber(String tableNumber);
}
