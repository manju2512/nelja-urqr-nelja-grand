package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.OrderItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, String> {
    List<OrderItem> findBySessionIdOrderByBatchNumberAscCreatedAtAsc(String sessionId);
    List<OrderItem> findByOrderIdOrderByCreatedAtAsc(String orderId);
    List<OrderItem> findByTicketIdOrderByCreatedAtAsc(String ticketId);
    List<OrderItem> findByTicketIdInOrderByCreatedAtAsc(List<String> ticketIds);
    List<OrderItem> findByTableNumberAndSeatNumber(String tableNumber, int seatNumber);

    @Query("SELECT i.menuItemId, SUM(i.lineTotal) FROM OrderItem i WHERE i.orderId IN :orderIds GROUP BY i.menuItemId")
    List<Object[]> sumLineTotalsByMenuItemForOrders(@Param("orderIds") List<String> orderIds);
}
