package com.restorexpro.storage;

import com.restorexpro.backup.BackupSession;
import com.restorexpro.backup.BackupSessionStatus;
import com.restorexpro.database.BackupSessionRepository;
import com.restorexpro.database.DestinationRepository;
import com.restorexpro.database.FileMetadataRepository;
import com.restorexpro.notifications.NotificationSeverity;
import com.restorexpro.notifications.NotificationService;
import com.restorexpro.notifications.NotificationType;
import com.restorexpro.utils.WindowsPathUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.filechooser.FileSystemView;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages backup destinations, Windows drive/share classification, free-space monitoring, and storage analytics.
 */
public class StorageDestinationService {

    private static final Logger LOG = LoggerFactory.getLogger(StorageDestinationService.class);

    public record ValidationResult(boolean valid, boolean available, long freeBytes, long totalBytes, String message) {
    }

    public record StorageSummary(
            long totalBackupBytes,
            long availableDestinationBytes,
            long totalDestinationCapacityBytes,
            int totalSessions,
            Map<String, Long> storageByJob,
            Map<String, Long> storageByFileType,
            List<BackupSession> largestSessions
    ) {
    }

    private final DestinationRepository destinationRepository;
    private final BackupSessionRepository sessionRepository;
    private final FileMetadataRepository fileMetadataRepository;
    private final NotificationService notificationService;

    public StorageDestinationService(
            DestinationRepository destinationRepository,
            BackupSessionRepository sessionRepository,
            FileMetadataRepository fileMetadataRepository,
            NotificationService notificationService) {
        this.destinationRepository = destinationRepository;
        this.sessionRepository = sessionRepository;
        this.fileMetadataRepository = fileMetadataRepository;
        this.notificationService = notificationService;
    }

    public StorageDestination registerOrUpdateDestination(String label, Path path, DestinationType explicitType) {
        Path normalized = path.toAbsolutePath().normalize();
        DestinationType type = explicitType != null ? explicitType : detectDestinationType(normalized);
        StorageDestination existing = destinationRepository.findByPath(normalized.toString()).orElse(null);
        StorageDestination dest = existing != null ? existing : new StorageDestination(label, normalized.toString(), type);
        if (label != null && !label.isBlank()) {
            dest.setLabel(label.trim());
        }
        dest.setDestinationType(type);
        refreshDestinationStatus(dest);
        destinationRepository.save(dest);
        return dest;
    }

    public List<StorageDestination> listAllAndRefresh() {
        List<StorageDestination> all = destinationRepository.findAll();
        for (StorageDestination d : all) {
            boolean wasAvailable = d.isAvailable();
            refreshDestinationStatus(d);
            destinationRepository.save(d);
            if (wasAvailable && !d.isAvailable() && notificationService != null) {
                notificationService.notify(
                        NotificationType.DESTINATION_UNAVAILABLE,
                        NotificationSeverity.WARNING,
                        "Destination Disconnected: " + d.getLabel(),
                        "Destination path is no longer reachable: " + d.getPath()
                );
            }
        }
        return all;
    }

    public void deleteDestination(String id) {
        destinationRepository.delete(id);
    }

    public void refreshDestinationStatus(StorageDestination dest) {
        Path path = Path.of(dest.getPath());
        ValidationResult res = validateDestination(path, 0L, List.of());
        dest.setAvailable(res.available());
        dest.setFreeBytes(res.freeBytes());
        dest.setTotalBytes(res.totalBytes());
        dest.setLastCheckedAt(System.currentTimeMillis());
    }

    /**
     * Validates reachability, writeability, non-recursion against source folders, and minimum required space.
     */
    public ValidationResult validateDestination(Path destPath, long requiredBytes, List<String> sourcePaths) {
        if (destPath == null) {
            return new ValidationResult(false, false, 0, 0, "Destination path is empty.");
        }
        Path normDest = destPath.toAbsolutePath().normalize();

        // Guard against placing backup destination inside one of the source directories
        if (sourcePaths != null) {
            for (String src : sourcePaths) {
                Path normSrc = Path.of(src).toAbsolutePath().normalize();
                if (normDest.startsWith(normSrc)) {
                    return new ValidationResult(false, false, 0, 0,
                            "Destination cannot be inside a source folder (" + normSrc + ").");
                }
            }
        }

        try {
            Path probeRoot = findExistingAncestor(normDest);
            if (probeRoot == null || !Files.exists(probeRoot)) {
                return new ValidationResult(false, false, 0, 0, "Drive or network share is not accessible: " + normDest);
            }
            if (!Files.exists(normDest)) {
                Files.createDirectories(normDest);
            }
            if (!Files.isDirectory(normDest)) {
                return new ValidationResult(false, false, 0, 0, "Destination path is not a directory: " + normDest);
            }

            // Probe write permission safely
            Path probeFile = normDest.resolve(".rxpro_write_test_" + System.nanoTime());
            Files.writeString(probeFile, "ok");
            Files.deleteIfExists(probeFile);

            FileStore store = Files.getFileStore(normDest);
            long free = store.getUsableSpace();
            long total = store.getTotalSpace();

            if (requiredBytes > 0 && free < requiredBytes) {
                return new ValidationResult(false, true, free, total,
                        "Insufficient free space on destination. Required: " + requiredBytes + " bytes, Available: " + free + " bytes.");
            }
            return new ValidationResult(true, true, free, total, "Destination available and writable.");
        } catch (IOException | SecurityException ex) {
            LOG.debug("Destination validation failed for {}: {}", normDest, ex.getMessage());
            return new ValidationResult(false, false, 0, 0, "Destination unavailable or not writable: " + ex.getMessage());
        }
    }

    public DestinationType detectDestinationType(Path path) {
        if (WindowsPathUtils.isNetworkShare(path)) {
            return DestinationType.NETWORK_SHARE;
        }
        try {
            Path root = path.toAbsolutePath().normalize().getRoot();
            if (root != null) {
                File rootFile = root.toFile();
                String desc = FileSystemView.getFileSystemView().getSystemTypeDescription(rootFile);
                if (desc != null) {
                    String lower = desc.toLowerCase(Locale.ROOT);
                    if (lower.contains("removable") || lower.contains("usb")) {
                        return DestinationType.EXTERNAL_USB;
                    }
                    if (lower.contains("network")) {
                        return DestinationType.NETWORK_SHARE;
                    }
                }
                String rootStr = root.toString().toUpperCase(Locale.ROOT);
                if (!rootStr.startsWith("C:") && Files.exists(root)) {
                    return DestinationType.SECONDARY_PARTITION;
                }
            }
        } catch (Exception ignored) {
        }
        return DestinationType.USER_FOLDER;
    }

    public List<Path> discoverAvailableSystemRoots() {
        List<Path> roots = new ArrayList<>();
        for (File root : File.listRoots()) {
            if (root.exists() && root.canRead()) {
                roots.add(root.toPath());
            }
        }
        return roots;
    }

    public StorageSummary buildStorageSummary() {
        List<BackupSession> sessions = sessionRepository.findAll().stream()
                .filter(s -> s.getStatus() == BackupSessionStatus.COMPLETED)
                .toList();

        long totalBackupBytes = 0;
        Map<String, Long> byJob = new LinkedHashMap<>();
        for (BackupSession s : sessions) {
            long sz = s.getStoredBytes() > 0 ? s.getStoredBytes() : s.getTotalBytes();
            totalBackupBytes += sz;
            byJob.merge(s.getJobName(), sz, Long::sum);
        }

        List<StorageDestination> dests = listAllAndRefresh();
        long freeTotal = 0;
        long capTotal = 0;
        for (StorageDestination d : dests) {
            if (d.isAvailable()) {
                freeTotal += d.getFreeBytes();
                capTotal += d.getTotalBytes();
            }
        }

        List<BackupSession> largest = sessions.stream()
                .sorted(Comparator.comparingLong(BackupSession::getStoredBytes).reversed())
                .limit(10)
                .toList();

        Map<String, Long> byType = fileMetadataRepository.aggregateSizeByExtension();
        return new StorageSummary(totalBackupBytes, freeTotal, capTotal, sessions.size(), byJob, byType, largest);
    }

    private Path findExistingAncestor(Path path) {
        Path cur = path;
        while (cur != null) {
            if (Files.exists(cur)) {
                return cur;
            }
            cur = cur.getParent();
        }
        return null;
    }
}
