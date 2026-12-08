package com.thoogudeepa.enterprise.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "hardware_devices")
public class HardwareDevice {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(nullable = false)
    private String name;

    @Column(name = "device_type", nullable = false)
    private String deviceType;

    @Column(nullable = false)
    private String location;

    @Column(name = "ip_address")
    private String ipAddress;

    @Column(nullable = false)
    private String status = "ONLINE";

    @Column(name = "paper_level_pct", nullable = false)
    private int paperLevelPct = 100;

    @Column(name = "last_ping_at", nullable = false)
    private Instant lastPingAt = Instant.now();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDeviceType() { return deviceType; }
    public void setDeviceType(String deviceType) { this.deviceType = deviceType; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getPaperLevelPct() { return paperLevelPct; }
    public void setPaperLevelPct(int paperLevelPct) { this.paperLevelPct = paperLevelPct; }
    public Instant getLastPingAt() { return lastPingAt; }
    public void setLastPingAt(Instant lastPingAt) { this.lastPingAt = lastPingAt; }
}
