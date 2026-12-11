package com.restorexpro.integrity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class IntegrityReport {
    private String id = UUID.randomUUID().toString();
    private String sessionId;
    private String jobName;
    private String checkType;
    private long totalChecked;
    private long validCount;
    private long missingCount;
    private long modifiedCount;
    private long corruptedCount;
    private IntegrityStatus status = IntegrityStatus.VERIFIED;
    private long checkedAt = System.currentTimeMillis();
    private List<IntegrityIssue> issues = new ArrayList<>();

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getJobName() {
        return jobName;
    }

    public void setJobName(String jobName) {
        this.jobName = jobName;
    }

    public String getCheckType() {
        return checkType;
    }

    public void setCheckType(String checkType) {
        this.checkType = checkType;
    }

    public long getTotalChecked() {
        return totalChecked;
    }

    public void setTotalChecked(long totalChecked) {
        this.totalChecked = totalChecked;
    }

    public long getValidCount() {
        return validCount;
    }

    public void setValidCount(long validCount) {
        this.validCount = validCount;
    }

    public long getMissingCount() {
        return missingCount;
    }

    public void setMissingCount(long missingCount) {
        this.missingCount = missingCount;
    }

    public long getModifiedCount() {
        return modifiedCount;
    }

    public void setModifiedCount(long modifiedCount) {
        this.modifiedCount = modifiedCount;
    }

    public long getCorruptedCount() {
        return corruptedCount;
    }

    public void setCorruptedCount(long corruptedCount) {
        this.corruptedCount = corruptedCount;
    }

    public IntegrityStatus getStatus() {
        return status;
    }

    public void setStatus(IntegrityStatus status) {
        this.status = status;
    }

    public long getCheckedAt() {
        return checkedAt;
    }

    public void setCheckedAt(long checkedAt) {
        this.checkedAt = checkedAt;
    }

    public List<IntegrityIssue> getIssues() {
        return issues;
    }

    public void setIssues(List<IntegrityIssue> issues) {
        this.issues = issues == null ? new ArrayList<>() : issues;
    }
}
