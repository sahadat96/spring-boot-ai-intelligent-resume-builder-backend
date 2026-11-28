package com.opticareer.app.modules.resume.infrastructure.persistence;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Immutable resume version snapshot protected by database trigger {@code resume.reject_version_update}.
 * Must remain insert-only (never extends JpaAudit since schema carries created_at only).
 */
@Entity
@Table(name = "resume_versions", schema = "resume")
public class ResumeVersionEntity {

    @Id
    private UUID id;

    @Column(name = "resume_id", nullable = false, updatable = false)
    private UUID resumeId;

    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", nullable = false, columnDefinition = "jsonb", updatable = false)
    private ResumeContent content;

    @Column(name = "schema_version", nullable = false, updatable = false)
    private int schemaVersion = 1;

    @Column(name = "reason", nullable = false, length = 20, updatable = false)
    private String reason;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getResumeId() { return resumeId; }
    public void setResumeId(UUID resumeId) { this.resumeId = resumeId; }
    public int getNumber() { return number; }
    public void setNumber(int number) { this.number = number; }
    public ResumeContent getContent() { return content; }
    public void setContent(ResumeContent content) { this.content = content; }
    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
