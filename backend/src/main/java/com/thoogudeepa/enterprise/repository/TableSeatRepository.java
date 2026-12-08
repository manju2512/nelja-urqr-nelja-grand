package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.TableSeat;
import com.thoogudeepa.enterprise.domain.enums.SeatStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface TableSeatRepository extends JpaRepository<TableSeat, String> {
    List<TableSeat> findByTableNumberOrderBySeatNumberAsc(String tableNumber);
    Optional<TableSeat> findByTableNumberAndSeatNumber(String tableNumber, int seatNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM TableSeat s WHERE s.tableNumber = :tableNumber AND s.seatNumber = :seatNumber")
    Optional<TableSeat> findByTableNumberAndSeatNumberForUpdate(@Param("tableNumber") String tableNumber, @Param("seatNumber") int seatNumber);

    List<TableSeat> findByDeviceTokenAndStatus(String deviceToken, SeatStatus status);
    List<TableSeat> findByTableNumberAndStatus(String tableNumber, SeatStatus status);
}
