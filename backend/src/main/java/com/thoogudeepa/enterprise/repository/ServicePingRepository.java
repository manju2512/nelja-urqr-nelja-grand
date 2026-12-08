package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.ServicePing;
import com.thoogudeepa.enterprise.domain.enums.PingStatus;
import com.thoogudeepa.enterprise.domain.enums.PingType;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ServicePingRepository extends JpaRepository<ServicePing, String> {
    List<ServicePing> findByStatusOrderByCreatedAtDesc(PingStatus status);
    List<ServicePing> findByTableNumberAndSeatNumberAndStatusAndTypeIn(
            String tableNumber, int seatNumber, PingStatus status, List<PingType> types);
    List<ServicePing> findByTableNumberAndStatus(String tableNumber, PingStatus status);
}
