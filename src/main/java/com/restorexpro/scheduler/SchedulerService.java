package com.restorexpro.scheduler;

import com.restorexpro.backup.BackupEngine;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.database.BackupJobRepository;
import com.restorexpro.database.ScheduleRepository;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.settings.SettingsService;
import com.restorexpro.utils.WindowsPathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Manages backup schedules, missed-job recovery, in-app execution while running,
 * and Windows Task Scheduler (schtasks.exe) integration.
 */
public class SchedulerService {

    private static final Logger LOG = LoggerFactory.getLogger(SchedulerService.class);

    public record WindowsTaskResult(boolean success, String command, String output) {
    }

    private final ScheduleRepository scheduleRepository;
    private final BackupJobRepository jobRepository;
    private final BackupEngine backupEngine;
    private final NotificationService notificationService;
    private final SettingsService settingsService;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "restorex-scheduler");
        t.setDaemon(true);
        return t;
    });
    private Consumer<BackupSchedule> onScheduleExecuted;

    public SchedulerService(
            ScheduleRepository scheduleRepository,
            BackupJobRepository jobRepository,
            BackupEngine backupEngine,
            NotificationService notificationService,
            SettingsService settingsService) {
        this.scheduleRepository = scheduleRepository;
        this.jobRepository = jobRepository;
        this.backupEngine = backupEngine;
        this.notificationService = notificationService;
        this.settingsService = settingsService;
    }

    public void setOnScheduleExecuted(Consumer<BackupSchedule> onScheduleExecuted) {
        this.onScheduleExecuted = onScheduleExecuted;
    }

    public void start() {
        checkMissedJobsOnStartup();
        executor.scheduleAtFixedRate(this::tick, 15, 30, TimeUnit.SECONDS);
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    public BackupSchedule saveSchedule(BackupSchedule schedule) {
        long next = computeNextRunMillis(schedule, System.currentTimeMillis());
        schedule.setNextRunAt(next);
        scheduleRepository.save(schedule);
        return schedule;
    }

    public List<BackupSchedule> listSchedules() {
        return scheduleRepository.findAll();
    }

    public void deleteSchedule(String id) {
        scheduleRepository.delete(id);
    }

    public long computeNextRunMillis(BackupSchedule s, long fromMillis) {
        if (!s.isEnabled()) {
            return 0L;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDateTime from = Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDateTime();
        LocalTime targetTime = parseTime(s.getStartTime());

        switch (s.getFrequency()) {
            case ONE_TIME -> {
                LocalDate date = (s.getRunDate() != null && !s.getRunDate().isBlank())
                        ? LocalDate.parse(s.getRunDate())
                        : from.toLocalDate();
                LocalDateTime candidate = LocalDateTime.of(date, targetTime);
                if (!candidate.isAfter(from)) {
                    return 0L;
                }
                return candidate.atZone(zone).toInstant().toEpochMilli();
            }
            case DAILY -> {
                LocalDateTime candidate = LocalDateTime.of(from.toLocalDate(), targetTime);
                if (!candidate.isAfter(from)) {
                    candidate = candidate.plusDays(1);
                }
                return candidate.atZone(zone).toInstant().toEpochMilli();
            }
            case WEEKLY -> {
                Set<DayOfWeek> days = parseDays(s.getDaysOfWeek());
                if (days.isEmpty()) {
                    days.add(from.getDayOfWeek());
                }
                for (int offset = 0; offset <= 7; offset++) {
                    LocalDate d = from.toLocalDate().plusDays(offset);
                    if (days.contains(d.getDayOfWeek())) {
                        LocalDateTime candidate = LocalDateTime.of(d, targetTime);
                        if (candidate.isAfter(from)) {
                            return candidate.atZone(zone).toInstant().toEpochMilli();
                        }
                    }
                }
                return from.plusDays(7).atZone(zone).toInstant().toEpochMilli();
            }
            case MONTHLY -> {
                int dom = Math.max(1, Math.min(28, s.getDayOfMonth()));
                LocalDate baseDate = from.toLocalDate().withDayOfMonth(dom);
                LocalDateTime candidate = LocalDateTime.of(baseDate, targetTime);
                if (!candidate.isAfter(from)) {
                    candidate = LocalDateTime.of(baseDate.plusMonths(1), targetTime);
                }
                return candidate.atZone(zone).toInstant().toEpochMilli();
            }
            case CUSTOM -> {
                long mins = Math.max(1, s.getIntervalMinutes());
                return ZonedDateTime.of(from.plusMinutes(mins), zone).toInstant().toEpochMilli();
            }
        }
        return 0L;
    }

    private void checkMissedJobsOnStartup() {
        if (!settingsService.getSettings().isSchedulerEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (BackupSchedule s : scheduleRepository.findAll()) {
            if (!s.isEnabled() || s.getNextRunAt() <= 0 || s.getNextRunAt() >= now) {
                continue;
            }
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.SCHEDULED_MISSED,
                        NotificationSeverity.WARNING,
                        "Scheduled Backup Missed: " + s.getJobName(),
                        "Scheduled backup missed while RestoreX Pro was not running. Policy: " + s.getMissedPolicy().getDisplayName()
                );
            }
            if (s.getMissedPolicy() == MissedJobPolicy.RUN_IMMEDIATELY) {
                executor.submit(() -> runScheduledJob(s));
            } else {
                s.setLastStatus("MISSED_SKIPPED");
                s.setNextRunAt(computeNextRunMillis(s, now));
                if (s.getFrequency() == ScheduleFrequency.ONE_TIME) {
                    s.setEnabled(false);
                }
                scheduleRepository.save(s);
            }
        }
    }

    private void tick() {
        if (!settingsService.getSettings().isSchedulerEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (BackupSchedule s : scheduleRepository.findAll()) {
            if (!s.isEnabled() || s.getNextRunAt() <= 0) {
                continue;
            }
            if (s.getNextRunAt() <= now) {
                runScheduledJob(s);
            }
        }
    }

    private void runScheduledJob(BackupSchedule s) {
        long now = System.currentTimeMillis();
        BackupJob job = jobRepository.findById(s.getJobId()).orElse(null);
        if (job == null) {
            s.setEnabled(false);
            s.setLastStatus("JOB_DELETED");
            scheduleRepository.save(s);
            return;
        }
        if (job.isEncryptionEnabled()) {
            s.setLastRunAt(now);
            s.setLastStatus("SKIPPED_ENCRYPTED_NEEDS_PASSWORD");
            s.setNextRunAt(computeNextRunMillis(s, now));
            scheduleRepository.save(s);
            if (notificationService != null) {
                notificationService.notify(
                        NotificationType.SCHEDULED_MISSED,
                        NotificationSeverity.WARNING,
                        "Scheduled Encrypted Job Requires Password",
                        "Job '" + job.getName() + "' has encryption enabled; plaintext passwords are never stored, so run manually with password."
                );
            }
            return;
        }

        LOG.info("Executing scheduled backup job '{}'", job.getName());
        BackupSession result = backupEngine.executeBackup(job, job.getBackupType(), null, null, null);
        s.setLastRunAt(System.currentTimeMillis());
        s.setLastStatus(result.getStatus().name());
        if (s.getFrequency() == ScheduleFrequency.ONE_TIME) {
            s.setEnabled(false);
            s.setNextRunAt(0L);
        } else {
            s.setNextRunAt(computeNextRunMillis(s, System.currentTimeMillis()));
        }
        scheduleRepository.save(s);
        if (onScheduleExecuted != null) {
            onScheduleExecuted.accept(s);
        }
    }

    /**
     * Generates or executes a Windows Task Scheduler (schtasks.exe) command for headless/login execution.
     */
    public WindowsTaskResult registerWindowsTask(BackupSchedule schedule, String executablePath, boolean dryRun) {
        String taskName = "RestoreXPro_" + WindowsPathUtils.sanitizeFileName(schedule.getJobName()) + "_" + schedule.getId().substring(0, 6);
        String freqFlag = switch (schedule.getFrequency()) {
            case ONE_TIME -> "ONCE";
            case DAILY -> "DAILY";
            case WEEKLY -> "WEEKLY";
            case MONTHLY -> "MONTHLY";
            case CUSTOM -> "MINUTE";
        };

        List<String> cmd = new ArrayList<>(List.of(
                "schtasks", "/Create", "/F",
                "/TN", taskName,
                "/TR", "\"" + executablePath + "\" --run-job=" + schedule.getJobId(),
                "/SC", freqFlag
        ));
        if (schedule.getFrequency() == ScheduleFrequency.CUSTOM) {
            cmd.add("/MO");
            cmd.add(String.valueOf(Math.max(1, schedule.getIntervalMinutes())));
        } else {
            cmd.add("/ST");
            cmd.add(schedule.getStartTime() == null || schedule.getStartTime().isBlank() ? "02:00" : schedule.getStartTime());
        }
        if (schedule.getFrequency() == ScheduleFrequency.WEEKLY && schedule.getDaysOfWeek() != null && !schedule.getDaysOfWeek().isBlank()) {
            cmd.add("/D");
            cmd.add(schedule.getDaysOfWeek());
        }

        String commandText = String.join(" ", cmd);
        if (dryRun || !WindowsPathUtils.isWindows()) {
            return new WindowsTaskResult(true, commandText, "Preview generated. Run under Windows user account permissions (elevation required only for SYSTEM tasks).");
        }

        try {
            Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            int code = proc.waitFor();
            if (code == 0) {
                schedule.setWindowsTaskName(taskName);
                scheduleRepository.save(schedule);
            }
            return new WindowsTaskResult(code == 0, commandText, out.toString().trim());
        } catch (Exception ex) {
            return new WindowsTaskResult(false, commandText, "Failed invoking schtasks.exe: " + ex.getMessage());
        }
    }

    private LocalTime parseTime(String timeStr) {
        try {
            return LocalTime.parse(timeStr);
        } catch (Exception ex) {
            return LocalTime.of(2, 0);
        }
    }

    private Set<DayOfWeek> parseDays(String csv) {
        Set<DayOfWeek> set = new HashSet<>();
        if (csv == null) {
            return set;
        }
        for (String token : Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()) {
            switch (token.toUpperCase(Locale.ROOT)) {
                case "MON", "MONDAY" -> set.add(DayOfWeek.MONDAY);
                case "TUE", "TUESDAY" -> set.add(DayOfWeek.TUESDAY);
                case "WED", "WEDNESDAY" -> set.add(DayOfWeek.WEDNESDAY);
                case "THU", "THURSDAY" -> set.add(DayOfWeek.THURSDAY);
                case "FRI", "FRIDAY" -> set.add(DayOfWeek.FRIDAY);
                case "SAT", "SATURDAY" -> set.add(DayOfWeek.SATURDAY);
                case "SUN", "SUNDAY" -> set.add(DayOfWeek.SUNDAY);
                default -> {
                }
            }
        }
        return set;
    }
}
