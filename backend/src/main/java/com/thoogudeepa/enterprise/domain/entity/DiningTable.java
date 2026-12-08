package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.TableStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "dining_tables")
public class DiningTable {

    @Id
    private String id;

    @Column(name = "table_number", nullable = false, unique = true)
    private String tableNumber;

    @Column(nullable = false)
    private String section;

    @Column(nullable = false)
    private int capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TableStatus status = TableStatus.VACANT;

    @Column(name = "guest_count", nullable = false)
    private int guestCount = 0;

    @Column(name = "current_bill", nullable = false, precision = 12, scale = 2)
    private BigDecimal currentBill = BigDecimal.ZERO;

    @Column(name = "server_name", nullable = false)
    private String serverName = "Floor Captain";

    @Column(name = "kot_count", nullable = false)
    private int kotCount = 0;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "merge_group_id")
    private String mergeGroupId;

    @Column(name = "is_merge_confirmed", nullable = false)
    private boolean mergeConfirmed = false;

    @Column(name = "removed_chairs_json", nullable = false, columnDefinition = "TEXT")
    private String removedChairsJson = "[]";

    @Column(name = "seated_time")
    private Instant seatedTime;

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
    public String getSection() { return section; }
    public void setSection(String section) { this.section = section; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public TableStatus getStatus() { return status; }
    public void setStatus(TableStatus status) { this.status = status; }
    public int getGuestCount() { return guestCount; }
    public void setGuestCount(int guestCount) { this.guestCount = guestCount; }
    public BigDecimal getCurrentBill() { return currentBill; }
    public void setCurrentBill(BigDecimal currentBill) { this.currentBill = currentBill; }
    public String getServerName() { return serverName; }
    public void setServerName(String serverName) { this.serverName = serverName; }
    public int getKotCount() { return kotCount; }
    public void setKotCount(int kotCount) { this.kotCount = kotCount; }
    public String getMergeGroupId() { return mergeGroupId; }
    public void setMergeGroupId(String mergeGroupId) { this.mergeGroupId = mergeGroupId; }
    public boolean isMergeConfirmed() { return mergeConfirmed; }
    public void setMergeConfirmed(boolean mergeConfirmed) { this.mergeConfirmed = mergeConfirmed; }
    public String getRemovedChairsJson() { return removedChairsJson; }
    public void setRemovedChairsJson(String removedChairsJson) { this.removedChairsJson = removedChairsJson; }
    public Instant getSeatedTime() { return seatedTime; }
    public void setSeatedTime(Instant seatedTime) { this.seatedTime = seatedTime; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
