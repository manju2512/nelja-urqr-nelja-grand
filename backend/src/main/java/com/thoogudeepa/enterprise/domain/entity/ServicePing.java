package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.PingStatus;
import com.thoogudeepa.enterprise.domain.enums.PingType;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "service_pings")
public class ServicePing {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "table_number", nullable = false)
    private String tableNumber;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PingType type;

    @Column(name = "guest_name", nullable = false)
    private String guestName = "Guest";

    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PingStatus status = PingStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getSeatNumber() { return seatNumber; }
    public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }
    public PingType getType() { return type; }
    public void setType(PingType type) { this.type = type; }
    public String getGuestName() { return guestName; }
    public void setGuestName(String guestName) { this.guestName = guestName; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public PingStatus getStatus() { return status; }
    public void setStatus(PingStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Instant resolvedAt) { this.resolvedAt = resolvedAt; }
}
