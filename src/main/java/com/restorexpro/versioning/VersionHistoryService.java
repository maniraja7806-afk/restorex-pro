package com.restorexpro.versioning;

import com.restorexpro.database.FileVersionRepository;
import com.restorexpro.settings.SettingsService;

import java.util.List;

/**
 * Manages browsing, comparing, and enforcing retention limits on file versions.
 */
public class VersionHistoryService {

    private final FileVersionRepository repository;
    private final SettingsService settingsService;

    public VersionHistoryService(FileVersionRepository repository, SettingsService settingsService) {
        this.repository = repository;
        this.settingsService = settingsService;
    }

    public List<FileVersion> searchVersions(String query) {
        return repository.searchAllVersions(query);
    }

    public List<FileVersion> getVersionsForFile(String jobId, String relativePath) {
        return repository.findVersions(jobId, relativePath);
    }

    public String compareVersionsSummary(FileVersion older, FileVersion newer) {
        if (older == null || newer == null) {
            return "Select two versions to compare.";
        }
        long sizeDiff = newer.getFileSize() - older.getFileSize();
        boolean sameHash = older.getSha256Hash() != null && older.getSha256Hash().equalsIgnoreCase(newer.getSha256Hash());
        return String.format("v%d -> v%d | Size delta: %+d bytes | Content: %s",
                older.getVersionNumber(),
                newer.getVersionNumber(),
                sizeDiff,
                sameHash ? "Identical SHA-256" : "Modified SHA-256");
    }

    public int enforceMaxVersionsPerFile() {
        int limit = settingsService.getSettings().getMaxVersionsPerFile();
        return repository.cleanupOldVersions(limit);
    }
}
