package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import com.opticareer.app.platform.persistence.JpaAudit;
import jakarta.persistence.*;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "cover_letter_templates", schema = "cover_letter")
public class CoverLetterTemplateEntity extends JpaAudit {

    @Id
    @Column(name = "code", length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "badge", length = 100)
    private String badge;

    @Column(name = "tagline", nullable = false, length = 200)
    private String tagline = "";

    @Column(name = "description", nullable = false, length = 500)
    private String description = "";

    @Column(name = "category", nullable = false, length = 40)
    private String category = "MODERN";

    @Column(name = "supports_ats", nullable = false)
    private boolean supportsAts = true;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_premium", nullable = false)
    private boolean premiumOnly;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preview_config", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> previewConfig = Map.of();

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getBadge() { return badge; }
    public void setBadge(String badge) { this.badge = badge; }
    public String getTagline() { return tagline; }
    public void setTagline(String tagline) { this.tagline = tagline; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public boolean isSupportsAts() { return supportsAts; }
    public void setSupportsAts(boolean supportsAts) { this.supportsAts = supportsAts; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public boolean isPremiumOnly() { return premiumOnly; }
    public void setPremiumOnly(boolean premiumOnly) { this.premiumOnly = premiumOnly; }
    public Map<String, Object> getPreviewConfig() { return previewConfig; }
    public void setPreviewConfig(Map<String, Object> previewConfig) { this.previewConfig = previewConfig; }
}
