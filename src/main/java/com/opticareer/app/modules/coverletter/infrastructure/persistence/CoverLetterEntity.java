package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.resume.domain.ResumeChangeLogItem;
import com.opticareer.app.platform.persistence.JpaAudit;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "cover_letters", schema = "cover_letter")
public class CoverLetterEntity extends JpaAudit {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 150)
    private String title;

    @Column(name = "type", nullable = false, length = 16)
    private String type;

    @Column(name = "status", nullable = false, length = 16)
    private String status = "DRAFT";

    @Column(name = "template_code", nullable = false, length = 50)
    private String templateCode;

    @Column(name = "current_version_id", nullable = false)
    private UUID currentVersionId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "current_content", nullable = false, columnDefinition = "jsonb")
    private CoverLetterContent currentContent;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion = 1;

    @Column(name = "target_role", length = 150)
    private String targetRole;

    @Column(name = "target_job_description", columnDefinition = "text")
    private String targetJobDescription;

    @Column(name = "target_job_url", length = 500)
    private String targetJobUrl;

    @Column(name = "source_resume_id")
    private UUID sourceResumeId;

    @Column(name = "source_file_id")
    private UUID sourceFileId;

    @Column(name = "ats_score")
    private Integer atsScore;

    @Column(name = "last_analyzed_at")
    private Instant lastAnalyzedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ai_change_log", nullable = false, columnDefinition = "jsonb")
    private List<ResumeChangeLogItem> aiChangeLog = List.of();

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String templateCode) { this.templateCode = templateCode; }
    public UUID getCurrentVersionId() { return currentVersionId; }
    public void setCurrentVersionId(UUID currentVersionId) { this.currentVersionId = currentVersionId; }
    public CoverLetterContent getCurrentContent() { return currentContent; }
    public void setCurrentContent(CoverLetterContent currentContent) { this.currentContent = currentContent; }
    public int getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(int schemaVersion) { this.schemaVersion = schemaVersion; }
    public String getTargetRole() { return targetRole; }
    public void setTargetRole(String targetRole) { this.targetRole = targetRole; }
    public String getTargetJobDescription() { return targetJobDescription; }
    public void setTargetJobDescription(String targetJobDescription) { this.targetJobDescription = targetJobDescription; }
    public String getTargetJobUrl() { return targetJobUrl; }
    public void setTargetJobUrl(String targetJobUrl) { this.targetJobUrl = targetJobUrl; }
    public UUID getSourceResumeId() { return sourceResumeId; }
    public void setSourceResumeId(UUID sourceResumeId) { this.sourceResumeId = sourceResumeId; }
    public UUID getSourceFileId() { return sourceFileId; }
    public void setSourceFileId(UUID sourceFileId) { this.sourceFileId = sourceFileId; }
    public Integer getAtsScore() { return atsScore; }
    public void setAtsScore(Integer atsScore) { this.atsScore = atsScore; }
    public Instant getLastAnalyzedAt() { return lastAnalyzedAt; }
    public void setLastAnalyzedAt(Instant lastAnalyzedAt) { this.lastAnalyzedAt = lastAnalyzedAt; }
    public List<ResumeChangeLogItem> getAiChangeLog() { return aiChangeLog; }
    public void setAiChangeLog(List<ResumeChangeLogItem> aiChangeLog) { this.aiChangeLog = aiChangeLog; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
}
