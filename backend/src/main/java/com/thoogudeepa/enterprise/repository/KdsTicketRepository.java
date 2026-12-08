package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.KdsTicket;
import com.thoogudeepa.enterprise.domain.enums.TicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface KdsTicketRepository extends JpaRepository<KdsTicket, String> {
    List<KdsTicket> findByStatusNotOrderByCreatedAtAsc(TicketStatus status);
    List<KdsTicket> findByTableNumberAndStatusNotOrderByCreatedAtAsc(String tableNumber, TicketStatus status);
    List<KdsTicket> findByOrderId(String orderId);
    List<KdsTicket> findByOrderIdInOrderByCreatedAtAsc(List<String> orderIds);
}
