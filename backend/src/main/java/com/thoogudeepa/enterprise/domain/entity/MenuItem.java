package com.thoogudeepa.enterprise.domain.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "menu_items")
public class MenuItem {

    @Id
    private String id;

    @Version
    private long version = 0;
    public long getVersion() { return version; }

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private String category;

    @Column(name = "dietary_type", nullable = false)
    private String dietaryType = "NON_VEG";

    private String badge;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "prep_mode", nullable = false)
    private String prepMode = "Dum Pot";

    @Column(name = "options_group1_json", columnDefinition = "TEXT")
    private String optionsGroup1Json;

    @Column(name = "options_group2_json", columnDefinition = "TEXT")
    private String optionsGroup2Json;

    @Column(name = "is_86", nullable = false)
    private boolean is86 = false;

    @Column(name = "prep_delay_minutes", nullable = false)
    private int prepDelayMinutes = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void onUpdate() { this.updatedAt = Instant.now(); }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getDietaryType() { return dietaryType; }
    public void setDietaryType(String dietaryType) { this.dietaryType = dietaryType; }
    public String getBadge() { return badge; }
    public void setBadge(String badge) { this.badge = badge; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public String getPrepMode() { return prepMode; }
    public void setPrepMode(String prepMode) { this.prepMode = prepMode; }
    public String getOptionsGroup1Json() { return optionsGroup1Json; }
    public void setOptionsGroup1Json(String optionsGroup1Json) { this.optionsGroup1Json = optionsGroup1Json; }
    public String getOptionsGroup2Json() { return optionsGroup2Json; }
    public void setOptionsGroup2Json(String optionsGroup2Json) { this.optionsGroup2Json = optionsGroup2Json; }
    public boolean is86() { return is86; }
    public void set86(boolean is86) { this.is86 = is86; }
    public int getPrepDelayMinutes() { return prepDelayMinutes; }
    public void setPrepDelayMinutes(int prepDelayMinutes) { this.prepDelayMinutes = prepDelayMinutes; }
    public Instant getUpdatedAt() { return updatedAt; }
}
