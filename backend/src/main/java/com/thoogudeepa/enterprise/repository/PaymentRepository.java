package com.thoogudeepa.enterprise.repository;

import com.thoogudeepa.enterprise.domain.entity.Payment;
import com.thoogudeepa.enterprise.domain.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String> {
    Optional<Payment> findByRazorpayOrderId(String razorpayOrderId);
    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);
    List<Payment> findByOrderIdAndStatus(String orderId, PaymentStatus status);
    List<Payment> findByOrderIdInAndStatus(List<String> orderIds, PaymentStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") String id);
    Optional<Payment> findByGatewayRef(String gatewayRef);
    Optional<Payment> findTopByOrderIdOrderByCreatedAtDesc(String orderId);
    List<Payment> findByStatusAndConfirmedAtBetweenOrderByConfirmedAtDesc(PaymentStatus status, Instant start, Instant end);
    List<Payment> findByStatusOrderByConfirmedAtDesc(PaymentStatus status);
    boolean existsByTableNumberAndStatusAndConfirmedAtAfter(String tableNumber, PaymentStatus status, Instant after);
}
