package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.MenuItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MenuItemRepository extends JpaRepository<MenuItem, String> {
    List<MenuItem> findAllByOrderByIdAsc();
    Optional<MenuItem> findByNameIgnoreCase(String name);
}
