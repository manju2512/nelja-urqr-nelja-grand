package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "staff_members")
public class StaffMember {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StaffRole role;

    @JsonIgnore
    @Column(name = "pin_code", nullable = false)
    private String pinCode;

    @Column(name = "assigned_section", nullable = false)
    private String assignedSection = "ALL";

    @Column(nullable = false)
    private String status = "ON_DUTY";

    @Column(name = "cash_collected", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashCollected = BigDecimal.ZERO;

    @Column(name = "cash_handed_over", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashHandedOver = BigDecimal.ZERO;

    @Column(name = "tips_earned", nullable = false, precision = 12, scale = 2)
    private BigDecimal tipsEarned = BigDecimal.ZERO;

    @Column(name = "tips_paid", nullable = false, precision = 12, scale = 2)
    private BigDecimal tipsPaid = BigDecimal.ZERO;

    @Column(name = "shift_started_at")
    private Instant shiftStartedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public StaffRole getRole() { return role; }
    public void setRole(StaffRole role) { this.role = role; }
    public String getPinCode() { return pinCode; }
    public void setPinCode(String pinCode) { this.pinCode = pinCode; }
    public String getAssignedSection() { return assignedSection; }
    public void setAssignedSection(String assignedSection) { this.assignedSection = assignedSection; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getCashCollected() { return cashCollected; }
    public void setCashCollected(BigDecimal cashCollected) { this.cashCollected = cashCollected; }
    public BigDecimal getCashHandedOver() { return cashHandedOver; }
    public void setCashHandedOver(BigDecimal cashHandedOver) { this.cashHandedOver = cashHandedOver; }
    public BigDecimal getTipsEarned() { return tipsEarned; }
    public void setTipsEarned(BigDecimal tipsEarned) { this.tipsEarned = tipsEarned; }
    public BigDecimal getTipsPaid() { return tipsPaid; }
    public void setTipsPaid(BigDecimal tipsPaid) { this.tipsPaid = tipsPaid; }
    public Instant getShiftStartedAt() { return shiftStartedAt; }
    public void setShiftStartedAt(Instant shiftStartedAt) { this.shiftStartedAt = shiftStartedAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
