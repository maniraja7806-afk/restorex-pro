package com.restorexpro.reports;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.restorexpro.backup.BackupJob;
import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.database.BackupJobRepository;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.IntegrityReportRepository;
import com.restorexpro.database.RestoreHistoryRepository;
import com.restorexpro.database.SyncHistoryRepository;
import com.restorexpro.integrity.IntegrityReport;
import com.restorexpro.integrity.IntegrityStatus;
import com.restorexpro.restore.RestoreReport;
import com.restorexpro.storage.StorageDestination;
import com.restorexpro.storage.StorageDestinationService;
import com.restorexpro.sync.SyncReport;
import com.restorexpro.utils.FormatUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generates structured operational reports and exports them to CSV, JSON, and PDF.
 */
public class ReportService {

    public enum ReportCategory {
        BACKUP_HISTORY("Backup History"),
        BACKUP_JOB_DETAILS("Backup Job Details"),
        STORAGE_UTILIZATION("Storage Utilization"),
        FILE_INTEGRITY("File Integrity"),
        RESTORATION_HISTORY("Restoration History"),
        SYNCHRONIZATION_RESULTS("Synchronization Results"),
        FAILED_OPERATIONS("Failed Operations");

        private final String title;

        ReportCategory(String title) {
            this.title = title;
        }

        public String getTitle() {
            return title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public record GeneratedReport(
            ReportCategory category,
            long generatedAt,
            List<String> headers,
            List<List<String>> rows
    ) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final BackupJobRepository jobRepository;
    private final BackupSessionRepository sessionRepository;
    private final StorageDestinationService destinationService;
    private final IntegrityReportRepository integrityReportRepository;
    private final RestoreHistoryRepository restoreHistoryRepository;
    private final SyncHistoryRepository syncHistoryRepository;

    public ReportService(
            BackupJobRepository jobRepository,
            BackupSessionRepository sessionRepository,
            StorageDestinationService destinationService,
            IntegrityReportRepository integrityReportRepository,
            RestoreHistoryRepository restoreHistoryRepository,
            SyncHistoryRepository syncHistoryRepository) {
        this.jobRepository = jobRepository;
        this.sessionRepository = sessionRepository;
        this.destinationService = destinationService;
        this.integrityReportRepository = integrityReportRepository;
        this.restoreHistoryRepository = restoreHistoryRepository;
        this.syncHistoryRepository = syncHistoryRepository;
    }

    public GeneratedReport generate(ReportCategory category) {
        long now = System.currentTimeMillis();
        return switch (category) {
            case BACKUP_HISTORY -> {
                List<String> headers = List.of("Session ID", "Job", "Type", "Status", "Files", "Source Size", "Stored Size", "Verified", "Started");
                List<List<String>> rows = sessionRepository.findAll().stream().map(s -> List.of(
                        s.getId().substring(0, 8),
                        s.getJobName(),
                        s.getBackupType().name(),
                        s.getStatus().name(),
                        String.valueOf(s.getProcessedFiles()),
                        FormatUtils.formatBytes(s.getTotalBytes()),
                        FormatUtils.formatBytes(s.getStoredBytes()),
                        s.isVerified() ? "Yes" : "No",
                        FormatUtils.formatTimestamp(s.getStartedAt())
                )).toList();
                yield new GeneratedReport(category, now, headers, rows);
            }
            case BACKUP_JOB_DETAILS -> {
                List<String> headers = List.of("Job Name", "Type", "Sources", "Destination", "Compression", "Encrypted", "Last Status", "Last Run");
                List<List<String>> rows = jobRepository.findAll().stream().map(j -> List.of(
                        j.getName(),
                        j.getBackupType().name(),
                        String.join("; ", j.getSourcePaths()),
                        j.getDestinationPath(),
                        j.isCompressionEnabled() ? "ZIP L" + j.getCompressionLevel() : "None",
                        j.isEncryptionEnabled() ? "AES-256-GCM" : "No",
                        j.getLastStatus(),
                        FormatUtils.formatTimestamp(j.getLastRunAt())
                )).toList();
                yield new GeneratedReport(category, now, headers, rows);
            }
            case STORAGE_UTILIZATION -> {
                List<String> headers = List.of("Label", "Type", "Path", "Available", "Free Space", "Total Capacity");
                List<List<String>> rows = new ArrayList<>();
                for (StorageDestination d : destinationService.listAllAndRefresh()) {
                    rows.add(List.of(
                            d.getLabel(),
                            d.getDestinationType().getDisplayName(),
                            d.getPath(),
                            d.isAvailable() ? "Online" : "Offline",
                            FormatUtils.formatBytes(d.getFreeBytes()),
                            FormatUtils.formatBytes(d.getTotalBytes())
                    ));
                }
                yield new GeneratedReport(category, now, headers, rows);
            }
            case FILE_INTEGRITY -> {
                List<String> headers = List.of("Job", "Check Type", "Status", "Checked", "Valid", "Missing", "Modified", "Corrupted", "Timestamp");
                List<List<String>> rows = integrityReportRepository.findAll().stream().map(r -> List.of(
                        r.getJobName(),
                        r.getCheckType(),
                        r.getStatus().name(),
                        String.valueOf(r.getTotalChecked()),
                        String.valueOf(r.getValidCount()),
                        String.valueOf(r.getMissingCount()),
                        String.valueOf(r.getModifiedCount()),
                        String.valueOf(r.getCorruptedCount()),
                        FormatUtils.formatTimestamp(r.getCheckedAt())
                )).toList();
                yield new GeneratedReport(category, now, headers, rows);
            }
            case RESTORATION_HISTORY -> {
                List<String> headers = List.of("Job", "Target", "Policy", "Status", "Restored", "Skipped", "Renamed", "Failed", "Completed");
                List<List<String>> rows = restoreHistoryRepository.findAll().stream().map(r -> List.of(
                        r.getJobName(),
                        r.getTargetPath(),
                        r.getConflictPolicy().name(),
                        r.getStatus(),
                        String.valueOf(r.getFilesRestored()),
                        String.valueOf(r.getFilesSkipped()),
                        String.valueOf(r.getFilesRenamed()),
                        String.valueOf(r.getFilesFailed()),
                        FormatUtils.formatTimestamp(r.getCompletedAt())
                )).toList();
                yield new GeneratedReport(category, now, headers, rows);
            }
            case SYNCHRONIZATION_RESULTS -> {
                List<String> headers = List.of("Name", "Mode", "Source", "Target", "Copied", "Updated", "Deleted", "Conflicts", "Status");
                List<List<String>> rows = syncHistoryRepository.findAll().stream().map(r -> List.of(
                        r.getName(),
                        r.getMode().name(),
                        r.getSourcePath(),
                        r.getTargetPath(),
                        String.valueOf(r.getFilesCopied()),
                        String.valueOf(r.getFilesUpdated()),
                        String.valueOf(r.getFilesDeleted()),
                        String.valueOf(r.getConflictsDetected()),
                        r.getStatus()
                )).toList();
                yield new GeneratedReport(category, now, headers, rows);
            }
            case FAILED_OPERATIONS -> {
                List<String> headers = List.of("Category", "Target/Job", "Status", "Timestamp", "Details");
                List<List<String>> rows = new ArrayList<>();
                for (BackupSession s : sessionRepository.findAll()) {
                    if (s.getStatus() == BackupSessionStatus.FAILED || s.getStatus() == BackupSessionStatus.INTERRUPTED) {
                        rows.add(List.of("Backup", s.getJobName(), s.getStatus().name(),
                                FormatUtils.formatTimestamp(s.getStartedAt()),
                                s.getErrorMessage() == null ? "-" : s.getErrorMessage()));
                    }
                }
                for (IntegrityReport r : integrityReportRepository.findAll()) {
                    if (r.getStatus() != IntegrityStatus.VERIFIED) {
                        rows.add(List.of("Integrity", r.getJobName(), r.getStatus().name(),
                                FormatUtils.formatTimestamp(r.getCheckedAt()),
                                "Missing=" + r.getMissingCount() + ", Corrupted=" + r.getCorruptedCount()));
                    }
                }
                for (RestoreReport r : restoreHistoryRepository.findAll()) {
                    if (r.getFilesFailed() > 0 || "FAILED".equals(r.getStatus())) {
                        rows.add(List.of("Restore", r.getJobName(), r.getStatus(),
                                FormatUtils.formatTimestamp(r.getCompletedAt()),
                                "Failed files: " + r.getFilesFailed()));
                    }
                }
                for (SyncReport r : syncHistoryRepository.findAll()) {
                    if ("FAILED".equals(r.getStatus()) || r.getConflictsUnresolved() > 0) {
                        rows.add(List.of("Sync", r.getName(), r.getStatus(),
                                FormatUtils.formatTimestamp(r.getCompletedAt()),
                                "Unresolved conflicts: " + r.getConflictsUnresolved()));
                    }
                }
                yield new GeneratedReport(category, now, headers, rows);
            }
        };
    }

    public void exportCsv(GeneratedReport report, Path output) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(toCsvRow(report.headers())).append('\n');
        for (List<String> row : report.rows()) {
            sb.append(toCsvRow(row)).append('\n');
        }
        Files.writeString(output, sb.toString(), StandardCharsets.UTF_8);
    }

    public void exportJson(GeneratedReport report, Path output) throws IOException {
        List<Map<String, String>> objects = new ArrayList<>();
        for (List<String> row : report.rows()) {
            Map<String, String> obj = new LinkedHashMap<>();
            for (int i = 0; i < report.headers().size() && i < row.size(); i++) {
                obj.put(report.headers().get(i), row.get(i));
            }
            objects.add(obj);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("report", report.category().getTitle());
        root.put("generatedAt", FormatUtils.formatTimestamp(report.generatedAt()));
        root.put("rowCount", objects.size());
        root.put("records", objects);
        MAPPER.writeValue(output.toFile(), root);
    }

    public void exportPdf(GeneratedReport report, Path output) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font fontBold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font fontRegular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);

            float y = 785;
            cs.beginText();
            cs.setFont(fontBold, 16);
            cs.newLineAtOffset(42, y);
            cs.showText("RestoreX Pro - " + sanitizePdfText(report.category().getTitle()));
            cs.endText();

            y -= 20;
            cs.beginText();
            cs.setFont(fontRegular, 10);
            cs.newLineAtOffset(42, y);
            cs.showText("Generated: " + FormatUtils.formatTimestamp(report.generatedAt()) + " | Records: " + report.rows().size());
            cs.endText();

            y -= 24;
            cs.beginText();
            cs.setFont(fontBold, 9);
            cs.newLineAtOffset(42, y);
            cs.showText(truncate(String.join(" | ", report.headers()), 105));
            cs.endText();
            y -= 14;

            for (List<String> row : report.rows()) {
                if (y < 50) {
                    cs.close();
                    page = new PDPage(PDRectangle.A4);
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    y = 785;
                }
                cs.beginText();
                cs.setFont(fontRegular, 8.5f);
                cs.newLineAtOffset(42, y);
                cs.showText(truncate(sanitizePdfText(String.join(" | ", row)), 112));
                cs.endText();
                y -= 13;
            }
            cs.close();
            doc.save(output.toFile());
        }
    }

    private String toCsvRow(List<String> cols) {
        return cols.stream().map(c -> {
            String safe = c == null ? "" : c.replace("\"", "\"\"");
            return "\"" + safe + "\"";
        }).reduce((a, b) -> a + "," + b).orElse("");
    }

    private String sanitizePdfText(String s) {
        if (s == null) {
            return "";
        }
        return s.replaceAll("[\\r\\n\\t]+", " ").replaceAll("[^\\x20-\\x7E]", "?");
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
