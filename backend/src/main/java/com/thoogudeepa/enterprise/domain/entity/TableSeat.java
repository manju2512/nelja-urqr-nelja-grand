package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.SeatStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "table_seats", uniqueConstraints = @UniqueConstraint(columnNames = {"table_number", "seat_number"}))
public class TableSeat {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "table_number", nullable = false)
    private String tableNumber;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SeatStatus status = SeatStatus.VACANT;

    @Column(name = "active_order_id")
    private String activeOrderId;

    @Column(name = "active_session_id")
    private String activeSessionId;
    public String getActiveSessionId() { return activeSessionId; }
    public void setActiveSessionId(String activeSessionId) { this.activeSessionId = activeSessionId; }

    @Column(name = "device_token")
    private String deviceToken;

    @Column(name = "merged_group_key")
    private String mergedGroupKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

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
    public SeatStatus getStatus() { return status; }
    public void setStatus(SeatStatus status) { this.status = status; }
    public String getActiveOrderId() { return activeOrderId; }
    public void setActiveOrderId(String activeOrderId) { this.activeOrderId = activeOrderId; }
    public String getDeviceToken() { return deviceToken; }
    public void setDeviceToken(String deviceToken) { this.deviceToken = deviceToken; }
    public String getMergedGroupKey() { return mergedGroupKey; }
    public void setMergedGroupKey(String mergedGroupKey) { this.mergedGroupKey = mergedGroupKey; }
    public Instant getUpdatedAt() { return updatedAt; }
}
