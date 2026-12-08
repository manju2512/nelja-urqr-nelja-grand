package com.thoogudeepa.enterprise.domain.entity;

import com.thoogudeepa.enterprise.domain.enums.QueueStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "waiting_queue_tokens")
public class WaitingQueueToken {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(name = "token_number", nullable = false)
    private String tokenNumber;

    @Column(name = "guest_name", nullable = false)
    private String guestName;

    private String phone;

    @Column(name = "party_size", nullable = false)
    private int partySize;

    @Column(name = "preferred_section", nullable = false)
    private String preferredSection;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private QueueStatus status = QueueStatus.WAITING;

    @Column(name = "assigned_table")
    private String assignedTable;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "seated_at")
    private Instant seatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTokenNumber() { return tokenNumber; }
    public void setTokenNumber(String tokenNumber) { this.tokenNumber = tokenNumber; }
    public String getGuestName() { return guestName; }
    public void setGuestName(String guestName) { this.guestName = guestName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public int getPartySize() { return partySize; }
    public void setPartySize(int partySize) { this.partySize = partySize; }
    public String getPreferredSection() { return preferredSection; }
    public void setPreferredSection(String preferredSection) { this.preferredSection = preferredSection; }
    public QueueStatus getStatus() { return status; }
    public void setStatus(QueueStatus status) { this.status = status; }
    public String getAssignedTable() { return assignedTable; }
    public void setAssignedTable(String assignedTable) { this.assignedTable = assignedTable; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSeatedAt() { return seatedAt; }
    public void setSeatedAt(Instant seatedAt) { this.seatedAt = seatedAt; }
}
