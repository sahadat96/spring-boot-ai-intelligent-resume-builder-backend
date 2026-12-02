package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "cover_letter_versions", schema = "cover_letter")
public class CoverLetterVersionEntity {

    @Id
    private UUID id;

    @Column(name = "cover_letter_id", nullable = false)
    private UUID coverLetterId;

    @Column(name = "number", nullable = false)
    private int number;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", nullable = false, columnDefinition = "jsonb")
    private CoverLetterContent content;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion = 1;

    @Column(name = "reason", nullable = false, length = 20)
    private String reason;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getCoverLetterId() { return coverLetterId; }
    public void setCoverLetterId(UUID coverLetterId) { this.coverLetterId = coverLetterId; }
    public int getNumber() { return number; }
    public void setNumber(int number) { this.number = number; }
    public CoverLetterContent getContent() { return content; }
    public void setContent(CoverLetterContent content) { this.content = content; }
    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public UUID getCreatedBy() { return createdBy; }
    public void setCreatedBy(UUID createdBy) { this.createdBy = createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
