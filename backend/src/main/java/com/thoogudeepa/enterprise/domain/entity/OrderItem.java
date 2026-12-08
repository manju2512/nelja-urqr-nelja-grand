package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.ItemStage;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "ticket_id", nullable = false)
    private String ticketId;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "batch_number", nullable = false)
    private int batchNumber = 1;

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public int getBatchNumber() { return batchNumber; }
    public void setBatchNumber(int batchNumber) { this.batchNumber = batchNumber; }

    @Column(name = "menu_item_id")
    private String menuItemId;

    @Column(name = "table_number", nullable = false)
    private String tableNumber;

    @Column(name = "seat_number", nullable = false)
    private int seatNumber = 1;

    @Column(name = "original_seat_number", nullable = false)
    private int originalSeatNumber = 1;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int quantity = 1;

    @Column(name = "unit_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "add_ons_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal addOnsTotal = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ItemStage stage = ItemStage.PLACED;

    @Column(name = "prep_mode", nullable = false)
    private String prepMode = "Dum Pot";

    @Column(name = "selected_option")
    private String selectedOption;

    @Column(name = "add_ons_json", nullable = false, columnDefinition = "TEXT")
    private String addOnsJson = "[]";

    private String notes;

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
    public String getTicketId() { return ticketId; }
    public void setTicketId(String ticketId) { this.ticketId = ticketId; }
    public String getMenuItemId() { return menuItemId; }
    public void setMenuItemId(String menuItemId) { this.menuItemId = menuItemId; }
    public String getTableNumber() { return tableNumber; }
    public void setTableNumber(String tableNumber) { this.tableNumber = tableNumber; }
    public int getSeatNumber() { return seatNumber; }
    public void setSeatNumber(int seatNumber) { this.seatNumber = seatNumber; }
    public int getOriginalSeatNumber() { return originalSeatNumber; }
    public void setOriginalSeatNumber(int originalSeatNumber) { this.originalSeatNumber = originalSeatNumber; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
    public BigDecimal getAddOnsTotal() { return addOnsTotal; }
    public void setAddOnsTotal(BigDecimal addOnsTotal) { this.addOnsTotal = addOnsTotal; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public void setLineTotal(BigDecimal lineTotal) { this.lineTotal = lineTotal; }
    public ItemStage getStage() { return stage; }
    public void setStage(ItemStage stage) { this.stage = stage; }
    public String getPrepMode() { return prepMode; }
    public void setPrepMode(String prepMode) { this.prepMode = prepMode; }
    public String getSelectedOption() { return selectedOption; }
    public void setSelectedOption(String selectedOption) { this.selectedOption = selectedOption; }
    public String getAddOnsJson() { return addOnsJson; }
    public void setAddOnsJson(String addOnsJson) { this.addOnsJson = addOnsJson; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
