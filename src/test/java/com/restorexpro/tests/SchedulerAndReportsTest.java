package com.restorexpro.tests;

import com.restorexpro.app.AppContext;
import com.restorexpro.reports.ReportService;
import com.restorexpro.scheduler.BackupSchedule;
import com.restorexpro.scheduler.ScheduleFrequency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SchedulerAndReportsTest {

    @TempDir
    Path tempRoot;

    @Test
    void testScheduleCalculationsAndReportExports() throws Exception {
        Path dbPath = tempRoot.resolve("sched.db");
        try (AppContext ctx = new AppContext(dbPath)) {
            BackupSchedule daily = new BackupSchedule();
            daily.setJobId("job-1");
            daily.setJobName("Nightly");
            daily.setFrequency(ScheduleFrequency.DAILY);
            daily.setStartTime("03:30");
            daily.setEnabled(true);
            long next = ctx.getSchedulerService().computeNextRunMillis(daily, System.currentTimeMillis());
            assertTrue(next > System.currentTimeMillis());

            BackupSchedule custom = new BackupSchedule();
            custom.setFrequency(ScheduleFrequency.CUSTOM);
            custom.setIntervalMinutes(15);
            custom.setEnabled(true);
            long now = System.currentTimeMillis();
            long nextCustom = ctx.getSchedulerService().computeNextRunMillis(custom, now);
            assertTrue(nextCustom >= now + 14 * 60_000L);

            // Generate and export CSV, JSON, PDF reports
            ReportService.GeneratedReport report = ctx.getReportService().generate(ReportService.ReportCategory.BACKUP_HISTORY);
            Path csv = tempRoot.resolve("report.csv");
            Path json = tempRoot.resolve("report.json");
            Path pdf = tempRoot.resolve("report.pdf");

            ctx.getReportService().exportCsv(report, csv);
            ctx.getReportService().exportJson(report, json);
            ctx.getReportService().exportPdf(report, pdf);

            assertTrue(Files.size(csv) > 0);
            assertTrue(Files.size(json) > 0);
            assertTrue(Files.size(pdf) > 0);
        }
    }
}
