package com.thoogudeepa.enterprise.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "dining_sessions")
public class DiningSession {

    @Id
    private String id;

    @Column(name = "table_number", nullable = false)
    private String tableNumber;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    @Column(name = "device_token", nullable = false)
    private String deviceToken;

    @Column(name = "guest_name", nullable = false)
    private String guestName = "Guest";

    @Column(nullable = false)
    private String status = "ACTIVE";

    @Column(name = "batch_counter", nullable = false)
    private int batchCounter = 0;

    @Version
    private long version = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getSeatNumber() { return seatNumber; }
    public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }
    public String getDeviceToken() { return deviceToken; }
    public void setDeviceToken(String deviceToken) { this.deviceToken = deviceToken; }
    public String getGuestName() { return guestName; }
    public void setGuestName(String guestName) { this.guestName = guestName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getBatchCounter() { return batchCounter; }
    public void setBatchCounter(int batchCounter) { this.batchCounter = batchCounter; }
    public long getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
