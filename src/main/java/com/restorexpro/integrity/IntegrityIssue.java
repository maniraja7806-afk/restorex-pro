package com.restorexpro.integrity;

public class IntegrityIssue {
    private String relativePath;
    private String issueType;
    private String expectedHash;
    private String actualHash;
    private String description;

    public IntegrityIssue() {
    }

    public IntegrityIssue(String relativePath, String issueType, String expectedHash, String actualHash, String description) {
        this.relativePath = relativePath;
        this.issueType = issueType;
        this.expectedHash = expectedHash;
        this.actualHash = actualHash;
        this.description = description;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getIssueType() {
        return issueType;
    }

    public void setIssueType(String issueType) {
        this.issueType = issueType;
    }

    public String getExpectedHash() {
        return expectedHash;
    }

    public void setExpectedHash(String expectedHash) {
        this.expectedHash = expectedHash;
    }

    public String getActualHash() {
        return actualHash;
    }

    public void setActualHash(String actualHash) {
        this.actualHash = actualHash;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
