package com.restorexpro.scheduler;

import java.util.UUID;

public class BackupSchedule {
    private String id;
    private String jobId;
    private String jobName;
    private ScheduleFrequency frequency = ScheduleFrequency.DAILY;
    private String daysOfWeek = "MON,WED,FRI";
    private int dayOfMonth = 1;
    private int intervalMinutes = 60;
    private String startTime = "02:00";
    private String runDate = "";
    private boolean enabled = true;
    private MissedJobPolicy missedPolicy = MissedJobPolicy.RUN_IMMEDIATELY;
    private String windowsTaskName;
    private long lastRunAt;
    private long nextRunAt;
    private String lastStatus = "PENDING";
    private long createdAt;

    public BackupSchedule() {
        this.id = UUID.randomUUID().toString();
        this.createdAt = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getJobId() {
        return jobId;
    }

    public void setJobId(String jobId) {
        this.jobId = jobId;
    }

    public String getJobName() {
        return jobName;
    }

    public void setJobName(String jobName) {
        this.jobName = jobName;
    }

    public ScheduleFrequency getFrequency() {
        return frequency;
    }

    public void setFrequency(ScheduleFrequency frequency) {
        this.frequency = frequency;
    }

    public String getDaysOfWeek() {
        return daysOfWeek;
    }

    public void setDaysOfWeek(String daysOfWeek) {
        this.daysOfWeek = daysOfWeek;
    }

    public int getDayOfMonth() {
        return dayOfMonth;
    }

    public void setDayOfMonth(int dayOfMonth) {
        this.dayOfMonth = Math.max(1, Math.min(28, dayOfMonth));
    }

    public int getIntervalMinutes() {
        return intervalMinutes;
    }

    public void setIntervalMinutes(int intervalMinutes) {
        this.intervalMinutes = Math.max(1, intervalMinutes);
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getRunDate() {
        return runDate;
    }

    public void setRunDate(String runDate) {
        this.runDate = runDate;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public MissedJobPolicy getMissedPolicy() {
        return missedPolicy;
    }

    public void setMissedPolicy(MissedJobPolicy missedPolicy) {
        this.missedPolicy = missedPolicy;
    }

    public String getWindowsTaskName() {
        return windowsTaskName;
    }

    public void setWindowsTaskName(String windowsTaskName) {
        this.windowsTaskName = windowsTaskName;
    }

    public long getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(long lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public long getNextRunAt() {
        return nextRunAt;
    }

    public void setNextRunAt(long nextRunAt) {
        this.nextRunAt = nextRunAt;
    }

    public String getLastStatus() {
        return lastStatus;
    }

    public void setLastStatus(String lastStatus) {
        this.lastStatus = lastStatus;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
