package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.JournalLine;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface JournalLineRepository extends JpaRepository<JournalLine, String> {
    List<JournalLine> findByEntryId(String entryId);
}
