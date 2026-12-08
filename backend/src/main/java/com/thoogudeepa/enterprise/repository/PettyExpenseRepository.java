package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.PettyExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;

public interface PettyExpenseRepository extends JpaRepository<PettyExpense, String> {
    List<PettyExpense> findAllByOrderByCreatedAtDesc();
    List<PettyExpense> findByCreatedAtGreaterThanEqualOrderByCreatedAtDesc(Instant since);
    List<PettyExpense> findByShiftIdOrderByCreatedAtDesc(String shiftId);
}
