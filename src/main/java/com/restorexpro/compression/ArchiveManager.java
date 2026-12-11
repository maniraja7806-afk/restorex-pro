package com.restorexpro.compression;

import com.restorexpro.integrity.HashUtils;
import com.restorexpro.utils.WindowsPathUtils;
import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Streaming ZIP archive creation, inspection, verification, and selective extraction via Apache Commons Compress.
 */
public class ArchiveManager {

    private static final int BUFFER_SIZE = 64 * 1024;

    public record ArchiveInputItem(Path sourceFile, String entryPath) {
    }

    public record ArchiveEntryInfo(String name, long size, long compressedSize, long lastModifiedMs, long crc, boolean directory) {
    }

    public record ArchivedEntryDigest(String entryPath, String sha256Hash, long size) {
    }

    @FunctionalInterface
    public interface StreamProgressListener {
        void onChunkProcessed(String entryPath, long bytesJustWritten, boolean entryFinished, String entrySha256);
    }

    @FunctionalInterface
    public interface ExecutionCheckpoint {
        void checkPauseOrCancel() throws InterruptedException;
    }

    /**
     * Creates a ZIP archive by streaming every entry without loading entire files into memory.
     * Returns a map of entryPath -> SHA-256 hash computed on-the-fly while archiving.
     */
    public Map<String, ArchivedEntryDigest> createZipArchive(
            List<ArchiveInputItem> items,
            Path targetZip,
            int compressionLevel,
            StreamProgressListener progressListener,
            ExecutionCheckpoint checkpoint) throws IOException, InterruptedException {

        Path parent = targetZip.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Map<String, ArchivedEntryDigest> digests = new LinkedHashMap<>();
        int level = Math.max(0, Math.min(9, compressionLevel));

        try (OutputStream fos = new BufferedOutputStream(Files.newOutputStream(targetZip));
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(fos)) {
            zos.setLevel(level);
            zos.setUseZip64(Zip64Mode.AsNeeded);

            byte[] buffer = new byte[BUFFER_SIZE];
            for (ArchiveInputItem item : items) {
                if (checkpoint != null) {
                    checkpoint.checkPauseOrCancel();
                }

                Path safeSource = WindowsPathUtils.toLongAwarePath(item.sourceFile());
                long fileSize = Files.size(safeSource);
                FileTime mtime = Files.getLastModifiedTime(safeSource);

                ZipArchiveEntry entry = new ZipArchiveEntry(item.entryPath());
                entry.setSize(fileSize);
                entry.setLastModifiedTime(mtime);
                zos.putArchiveEntry(entry);

                MessageDigest md = HashUtils.newSha256();
                long entryBytes = 0;
                try (InputStream fis = new BufferedInputStream(Files.newInputStream(safeSource))) {
                    int read;
                    while ((read = fis.read(buffer)) != -1) {
                        if (checkpoint != null) {
                            checkpoint.checkPauseOrCancel();
                        }
                        zos.write(buffer, 0, read);
                        md.update(buffer, 0, read);
                        entryBytes += read;
                        if (progressListener != null) {
                            progressListener.onChunkProcessed(item.entryPath(), read, false, null);
                        }
                    }
                }
                zos.closeArchiveEntry();
                String hash = HexFormat.of().formatHex(md.digest());
                digests.put(item.entryPath(), new ArchivedEntryDigest(item.entryPath(), hash, entryBytes));
                if (progressListener != null) {
                    progressListener.onChunkProcessed(item.entryPath(), 0, true, hash);
                }
            }
            zos.finish();
        }
        return digests;
    }

    public List<ArchiveEntryInfo> listEntries(Path zipPath) throws IOException {
        List<ArchiveEntryInfo> entries = new ArrayList<>();
        try (ZipFile zipFile = ZipFile.builder().setPath(zipPath).get()) {
            Enumeration<ZipArchiveEntry> en = zipFile.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                entries.add(new ArchiveEntryInfo(
                        e.getName(),
                        e.getSize(),
                        e.getCompressedSize(),
                        e.getTime(),
                        e.getCrc(),
                        e.isDirectory()
                ));
            }
        }
        return entries;
    }

    public Map<String, String> computeArchiveEntryHashes(Path zipPath) throws IOException {
        Map<String, String> hashes = new LinkedHashMap<>();
        try (ZipFile zipFile = ZipFile.builder().setPath(zipPath).get()) {
            Enumeration<ZipArchiveEntry> en = zipFile.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                try (InputStream is = zipFile.getInputStream(e)) {
                    hashes.put(e.getName(), HashUtils.sha256(is));
                }
            }
        }
        return hashes;
    }

    public void extractSingleEntry(Path zipPath, String entryName, Path outputFile) throws IOException {
        try (ZipFile zipFile = ZipFile.builder().setPath(zipPath).get()) {
            ZipArchiveEntry entry = zipFile.getEntry(entryName);
            if (entry == null) {
                throw new IOException("Entry not found in archive: " + entryName);
            }
            Path safeOut = WindowsPathUtils.toLongAwarePath(outputFile);
            Path parent = safeOut.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (InputStream is = zipFile.getInputStream(entry);
                 OutputStream os = new BufferedOutputStream(Files.newOutputStream(safeOut))) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    os.write(buffer, 0, read);
                }
            }
        }
    }

    public List<String> extractEntries(Path zipPath, Set<String> selectedEntries, Path destinationDir) throws IOException {
        List<String> extracted = new ArrayList<>();
        try (ZipFile zipFile = ZipFile.builder().setPath(zipPath).get()) {
            Enumeration<ZipArchiveEntry> en = zipFile.getEntries();
            byte[] buffer = new byte[BUFFER_SIZE];
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                if (selectedEntries != null && !selectedEntries.isEmpty() && !selectedEntries.contains(e.getName())) {
                    continue;
                }
                Path outFile = WindowsPathUtils.resolveSafely(destinationDir, e.getName());
                Path safeOut = WindowsPathUtils.toLongAwarePath(outFile);
                Path parent = safeOut.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try (InputStream is = zipFile.getInputStream(e);
                     OutputStream os = new BufferedOutputStream(Files.newOutputStream(safeOut))) {
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        os.write(buffer, 0, read);
                    }
                }
                extracted.add(e.getName());
            }
        }
        return extracted;
    }
}
