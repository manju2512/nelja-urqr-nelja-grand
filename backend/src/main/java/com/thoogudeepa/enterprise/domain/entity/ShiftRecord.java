package com.thoogudeepa.enterprise.domain.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "shift_records")
public class ShiftRecord {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "shift_name", nullable = false)
    private String shiftName;

    @Column(name = "manager_name", nullable = false)
    private String managerName;

    @Column(name = "opening_float", nullable = false, precision = 12, scale = 2)
    private BigDecimal openingFloat = new BigDecimal("50000.00");

    @Column(name = "counter_cash_sales", nullable = false, precision = 12, scale = 2)
    private BigDecimal counterCashSales = BigDecimal.ZERO;

    @Column(name = "waiter_cash_handovers", nullable = false, precision = 12, scale = 2)
    private BigDecimal waiterCashHandovers = BigDecimal.ZERO;

    @Column(name = "counter_locked", nullable = false)
    private boolean counterLocked = false;

    @Column(nullable = false)
    private String status = "ACTIVE";

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "closed_at")
    private Instant closedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getShiftName() { return shiftName; }
    public void setShiftName(String shiftName) { this.shiftName = shiftName; }
    public String getManagerName() { return managerName; }
    public void setManagerName(String managerName) { this.managerName = managerName; }
    public BigDecimal getOpeningFloat() { return openingFloat; }
    public void setOpeningFloat(BigDecimal openingFloat) { this.openingFloat = openingFloat; }
    public BigDecimal getCounterCashSales() { return counterCashSales; }
    public void setCounterCashSales(BigDecimal counterCashSales) { this.counterCashSales = counterCashSales; }
    public BigDecimal getWaiterCashHandovers() { return waiterCashHandovers; }
    public void setWaiterCashHandovers(BigDecimal waiterCashHandovers) { this.waiterCashHandovers = waiterCashHandovers; }
    public boolean isCounterLocked() { return counterLocked; }
    public void setCounterLocked(boolean counterLocked) { this.counterLocked = counterLocked; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
}
