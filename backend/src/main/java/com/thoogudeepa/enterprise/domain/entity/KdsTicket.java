package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.OrderSource;
import com.thoogudeepa.enterprise.domain.enums.TicketStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "kds_tickets")
public class KdsTicket {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "batch_number", nullable = false)
    private int batchNumber = 1;

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public int getBatchNumber() { return batchNumber; }
    public void setBatchNumber(int batchNumber) { this.batchNumber = batchNumber; }

    @Column(name = "table_number", nullable = false)
    private String tableNumber;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber = 1;

    @Column(name = "server_name", nullable = false)
    private String serverName = "System";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status = TicketStatus.NEW;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderSource source = OrderSource.CUSTOMER;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getSeatNumber() { return seatNumber; }
    public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }
    public String getServerName() { return serverName; }
    public void setServerName(String serverName) { this.serverName = serverName; }
    public TicketStatus getStatus() { return status; }
    public void setStatus(TicketStatus status) { this.status = status; }
    public OrderSource getSource() { return source; }
    public void setSource(OrderSource source) { this.source = source; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
