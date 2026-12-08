package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.DiningSession;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DiningSessionRepository extends JpaRepository<DiningSession, String> {
    Optional<DiningSession> findFirstByTableNumberAndSeatNumberAndStatusOrderByCreatedAtDesc(
            String tableNumber, int seatNumber, String status);
    Optional<DiningSession> findFirstByDeviceTokenAndStatusOrderByCreatedAtDesc(String deviceToken, String status);
    List<DiningSession> findByTableNumberAndStatus(String tableNumber, String status);
}
