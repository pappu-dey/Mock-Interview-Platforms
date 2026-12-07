package com.mockinterview.mock_interview.dto.resume;

import java.time.LocalDate;

public class ResumeDto {

    private Integer resumeId;
    private Integer userId;
    private String resumeUrl;
    private LocalDate uploadDate;
    private String fileName;
    private Long fileSize;
    private String contentType;

    public ResumeDto() {
    }

    public ResumeDto(Integer resumeId, Integer userId, String resumeUrl, LocalDate uploadDate) {
        this.resumeId = resumeId;
        this.userId = userId;
        this.resumeUrl = resumeUrl;
        this.uploadDate = uploadDate;
    }

    public ResumeDto(Integer resumeId, Integer userId, String resumeUrl, LocalDate uploadDate,
                     String fileName, Long fileSize, String contentType) {
        this.resumeId = resumeId;
        this.userId = userId;
        this.resumeUrl = resumeUrl;
        this.uploadDate = uploadDate;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.contentType = contentType;
    }

    public Integer getResumeId() {
        return resumeId;
    }

    public void setResumeId(Integer resumeId) {
        this.resumeId = resumeId;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public String getResumeUrl() {
        return resumeUrl;
    }

    public void setResumeUrl(String resumeUrl) {
        this.resumeUrl = resumeUrl;
    }

    public LocalDate getUploadDate() {
        return uploadDate;
    }

    public void setUploadDate(LocalDate uploadDate) {
        this.uploadDate = uploadDate;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }
}
