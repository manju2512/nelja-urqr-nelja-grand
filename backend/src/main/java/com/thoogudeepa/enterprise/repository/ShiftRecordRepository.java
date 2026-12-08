package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.ShiftRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ShiftRecordRepository extends JpaRepository<ShiftRecord, String> {
    Optional<ShiftRecord> findFirstByStatusOrderByStartedAtDesc(String status);
    List<ShiftRecord> findAllByOrderByStartedAtDesc();
}
