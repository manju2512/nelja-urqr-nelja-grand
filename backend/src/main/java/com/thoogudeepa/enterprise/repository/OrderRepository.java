package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.Order;
import com.thoogudeepa.enterprise.domain.enums.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, String> {
    List<Order> findBySessionIdOrderByBatchNumberAsc(String sessionId);
    List<Order> findBySessionIdAndStatus(String sessionId, OrderStatus status);
    Optional<Order> findByIdempotencyKey(String idempotencyKey);
    List<Order> findByTableNumberAndStatus(String tableNumber, OrderStatus status);
    List<Order> findByTableNumberAndSeatNumberAndStatus(String tableNumber, int seatNumber, OrderStatus status);
    List<Order> findByStatusOrderByCreatedAtDesc(OrderStatus status);
    List<Order> findByStatusAndCreatedAtBetweenOrderByCreatedAtDesc(OrderStatus status, Instant start, Instant end);
}
