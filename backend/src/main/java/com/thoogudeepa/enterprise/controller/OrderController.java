package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.dto.OrderDtos;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public List<OrderDtos.OrderResponse> listActive(@RequestParam(required = false) String tableNumber) {
        return orderService.getActiveOrders(tableNumber).stream()
                .map(o -> orderService.toOrderResponse(o, false))
                .toList();
    }

    @PostMapping
    public OrderDtos.OrderResponse createOrder(@Valid @RequestBody OrderDtos.CreateOrderRequest req,
                                               @AuthenticationPrincipal AuthenticatedUser user) {
        boolean isCustomer = user != null && !user.isStaff();
        if (isCustomer && (user.tableNumber() == null || user.seatNumber() == null || user.sessionId() == null)) {
            throw new com.thoogudeepa.enterprise.exception.BusinessException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "UNBOUND_SESSION",
                    "Customer session token is missing table/seat/session binding");
        }
        String safeTable = isCustomer ? user.tableNumber() : req.tableNumber();
        Integer safeSeat = isCustomer ? user.seatNumber() : req.seatNumber();
        String safeSource = isCustomer ? "CUSTOMER" : req.source();
        String safeSessionId = isCustomer ? user.sessionId() : req.sessionId();
        String safeDevice = isCustomer ? user.id() : req.deviceToken();
        OrderDtos.CreateOrderRequest hardened = new OrderDtos.CreateOrderRequest(
                safeTable, safeSeat, req.guestName(), req.guestCount(), req.items(),
                safeDevice, safeSessionId, safeSource, req.serverName(), req.idempotencyKey(), req.promoCode()
        );
        return executeWithLockRetry(() -> orderService.createOrder(hardened));
    }

    @PostMapping("/{orderId}/items")
    public OrderDtos.OrderResponse addItems(@PathVariable String orderId,
                                            @Valid @RequestBody OrderDtos.AddItemsRequest req,
                                            @AuthenticationPrincipal AuthenticatedUser user) {
        return executeWithLockRetry(() -> orderService.addItemsToOrder(orderId, req, user));
    }

    private <T> T executeWithLockRetry(Supplier<T> action) {
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return action.get();
            } catch (ObjectOptimisticLockingFailureException | CannotAcquireLockException ex) {
                if (attempt == maxAttempts) throw ex;
                try {
                    Thread.sleep(ThreadLocalRandom.current().nextInt(15, 45) * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
        throw new IllegalStateException("Unreachable");
    }
}
