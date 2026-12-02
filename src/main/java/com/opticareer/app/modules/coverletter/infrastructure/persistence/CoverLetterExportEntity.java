package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import com.opticareer.app.platform.persistence.JpaAudit;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "cover_letter_exports", schema = "cover_letter")
public class CoverLetterExportEntity extends JpaAudit {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "cover_letter_id", nullable = false)
    private UUID coverLetterId;

    @Column(name = "version_id", nullable = false)
    private UUID versionId;

    @Column(name = "template_code", nullable = false, length = 50)
    private String templateCode;

    @Column(name = "format", nullable = false, length = 8)
    private String format;

    @Column(name = "file_id", nullable = false)
    private UUID fileId;

    @Column(name = "status", nullable = false, length = 16)
    private String status = "READY";

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "mime_type", nullable = false, length = 100)
    private String mimeType;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "content_bytes")
    private byte[] contentBytes;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getOwnerId() { return ownerId; }
    public void setOwnerId(UUID ownerId) { this.ownerId = ownerId; }
    public UUID getCoverLetterId() { return coverLetterId; }
    public void setCoverLetterId(UUID coverLetterId) { this.coverLetterId = coverLetterId; }
    public UUID getVersionId() { return versionId; }
    public void setVersionId(UUID versionId) { this.versionId = versionId; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String templateCode) { this.templateCode = templateCode; }
    public String getFormat() { return format; }
    public void setFormat(String format) { this.format = format; }
    public UUID getFileId() { return fileId; }
    public void setFileId(UUID fileId) { this.fileId = fileId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }
    public long getFileSize() { return fileSize; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }
    public String getSha256() { return sha256; }
    public void setSha256(String sha256) { this.sha256 = sha256; }
    public byte[] getContentBytes() { return contentBytes; }
    public void setContentBytes(byte[] contentBytes) { this.contentBytes = contentBytes; }
}
