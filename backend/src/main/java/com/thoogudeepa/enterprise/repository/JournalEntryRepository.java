package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.JournalEntry;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, String> {}
