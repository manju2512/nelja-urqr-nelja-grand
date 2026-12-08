package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.DiningTable;
import com.thoogudeepa.enterprise.domain.enums.TableStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface DiningTableRepository extends JpaRepository<DiningTable, String> {
    Optional<DiningTable> findByTableNumber(String tableNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM DiningTable t WHERE t.tableNumber = :tableNumber")
    Optional<DiningTable> findByTableNumberForUpdate(@Param("tableNumber") String tableNumber);

    List<DiningTable> findAllByOrderByTableNumberAsc();
    List<DiningTable> findByMergeGroupId(String mergeGroupId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM DiningTable t WHERE t.mergeGroupId = :groupId ORDER BY t.tableNumber ASC")
    List<DiningTable> findByMergeGroupIdForUpdate(@Param("groupId") String groupId);
    List<DiningTable> findByStatusOrderByCapacityAscTableNumberAsc(TableStatus status);
}
