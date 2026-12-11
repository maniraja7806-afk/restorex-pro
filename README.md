# RestoreX Pro

**RestoreX Pro** is a commercial-grade Windows backup, restoration, folder synchronization, and data protection desktop application built with **Java 21**, **JavaFX 21**, **SQLite**, **Apache Commons Compress**, **AES-256-GCM authenticated encryption**, and **SHA-256 integrity verification**.

![Java 21](https://img.shields.io/badge/Java-21%20LTS-blue)
![JavaFX 21](https://img.shields.io/badge/UI-JavaFX%2021-orange)
![SQLite](https://img.shields.io/badge/Catalog-SQLite%20WAL-lightgrey)
![Encryption](https://img.shields.io/badge/Encryption-AES--256--GCM-green)
![Tests](https://img.shields.io/badge/Tests-JUnit%205%20(9%2F9%20Passing)-brightgreen)

![RestoreX Pro Overview (Dark Theme)](docs/screenshots/01-overview-dark.png)

---

## Table of Contents

- [Features](#features)
- [Screenshots](#screenshots)
- [Technology Stack](#technology-stack)
- [Project Architecture](#project-architecture)
- [Cryptographic & Integrity Design](#cryptographic--integrity-design)
- [Reliability & Recovery Guarantees](#reliability--recovery-guarantees)
- [Getting Started](#getting-started)
- [Building the Windows Installer (`jpackage`)](#building-the-windows-installer-jpackage)
- [Keyboard Shortcuts](#keyboard-shortcuts)
- [Sample Backup Data](#sample-backup-data)
- [Documentation](#documentation)
- [Platform Notes & Honest Limitations](#platform-notes--honest-limitations)

---

## Features

### 1. Overview Dashboard (`Ctrl+1`)
- Real-time KPI cards: total backup storage, configured jobs, SHA-256 verified sessions, and online destination free space.
- Live active backup progress indicator with transfer speed and file counters.
- Visual storage charts by backup job (`BarChart`) and file extension (`PieChart`).
- Recent sessions and filterable notification/activity feed with acknowledgment controls.

### 2. Backup Center (`Ctrl+2`)
- Create, edit, search, and manage backup jobs with **multiple source folders**.
- **Full**, **Incremental**, and **Differential** backup strategies backed by SQLite file version metadata and SHA-256 content verification.
- Include and exclude glob file patterns (e.g., `*.docx`, `*.tmp`, `node_modules/**`).
- **ZIP Compression** (levels `0–9`, Zip64 streaming) and optional **AES-256-GCM Encryption** with password confirmation and explicit lost-password warnings.
- **Preview & Estimate Size** before execution, plus live **Start**, **Pause**, **Resume**, and **Cancel** controls with real-time throughput (`B/s`) and processed/skipped/failed counters.

### 3. Restore Center & File Version History (`Ctrl+3`)
- Browse completed backup sessions and search backed-up files across all sessions.
- Automatic **point-in-time cumulative snapshot reconstruction** for Incremental and Differential chains.
- Restore individual files, selected folders, or complete backups to **original locations** or a **custom target folder** (with optional folder-structure preservation).
- Pre-restore conflict detection with **`ASK`**, **`OVERWRITE`**, **`SKIP`**, and **`RENAME`** policies — never silently overwriting existing files.
- **File Version History** tab to search tracked revisions, compare size and SHA-256 metadata across versions, restore any historical revision, and prune excess versions.

### 4. File Synchronization (`Ctrl+4`)
- Modes: **One-Way**, **Two-Way**, **Mirror**, and **Preview-Only (Dry Run)**.
- Uses file sizes, timestamps, and SHA-256 hashes to classify additions, updates, mirror deletions, and two-way conflicts.
- Interactive operation preview table with per-file conflict resolution context menus (`Skip`, `Prefer Source`, `Prefer Target`, `Keep Newer`, `Keep Both Rename`). Never silently deletes files during conflict resolution.

### 5. Backup History & Alerts (`Ctrl+5`)
- Searchable backup session catalog filtered by status (`COMPLETED`, `FAILED`, `CANCELLED`, `INTERRUPTED`, `RUNNING`).
- Built-in ZIP archive entry inspector (original size, compressed size, CRC32) and one-click session integrity verification.
- Dedicated notification history with severity filtering (`SUCCESS`, `INFO`, `WARNING`, `ERROR`), search, and acknowledgment controls.

### 6. Storage Destinations & Analytics (`Ctrl+6`)
- Supports internal drives, external USB drives, secondary partitions, user-selected folders, and Windows UNC network shares (`\\server\share`).
- Availability checks, write-permission probes, recursive self-backup prevention, free-space monitoring, and missing destination warnings.
- **Backup Destination Switching** to repoint jobs safely when drives change.
- Visual storage analysis dashboard with largest backup sets and **Retention Cleanup Preview** (GFS policy: Keep Latest N, Daily, Weekly, Monthly, protecting the latest verified backup and active chain bases).

### 7. Integrity Checker (`Ctrl+7`)
- Verify backup archives and recalculate streaming SHA-256 digests **without restoring**.
- Compare live source folders against backed-up catalogs to detect missing, modified, or corrupted files.
- Persistent verification audit history and per-file expected vs. actual hash mismatch details.

### 8. Scheduler (`Ctrl+8`)
- **One-Time**, **Daily**, **Weekly** (day-of-week selection), **Monthly**, and **Custom Interval** schedules.
- Missed-job detection on startup with configurable **Run Immediately** or **Skip to Next** policy.
- Integrated **Windows Task Scheduler (`schtasks.exe`)** registration generator for unattended headless execution (`--run-job=<jobId>`).

### 9. Reports (`Ctrl+9`) & Settings (`Ctrl+0`)
- Generate 7 operational report categories (Backup History, Job Details, Storage Utilization, File Integrity, Restoration History, Synchronization Results, Failed Operations) and export to **CSV**, **JSON**, and **PDF**.
- Persistent settings for default directories, temp staging folder, compression, encryption, retention, notifications, scheduler, log level, and Dark/Light theme.

---

## Screenshots

| Overview (Dark Theme) | Backup Center |
|---|---|
| ![Overview Dark](docs/screenshots/01-overview-dark.png) | ![Backup Center](docs/screenshots/02-backup-center.png) |

| Restore Center | File Synchronization |
|---|---|
| ![Restore Center](docs/screenshots/03-restore-center.png) | ![File Sync](docs/screenshots/04-file-sync.png) |

| Storage Destinations | Integrity Checker |
|---|---|
| ![Destinations](docs/screenshots/05-storage-destinations.png) | ![Integrity](docs/screenshots/06-integrity-checker.png) |

| Overview (Light Theme) |
|---|
| ![Overview Light](docs/screenshots/07-overview-light.png) |

---

## Technology Stack

| Layer | Technology |
|---|---|
| Language & Runtime | Java 21 LTS |
| Desktop UI | JavaFX 21 (`javafx-controls`, `javafx-fxml`, `javafx-graphics`, `javafx-swing`) + CSS |
| Metadata Catalog | SQLite (`org.xerial:sqlite-jdbc`) with WAL mode, foreign keys & migrations |
| Compression & Archives | Apache Commons Compress (`ZipArchiveOutputStream` / `ZipFile`, Zip64) |
| Encryption | JCA `PBKDF2WithHmacSHA256` + chunked `AES/GCM/NoPadding` (256-bit) |
| Integrity Hashing | Streaming `SHA-256` |
| Reporting | Jackson Databind (JSON), Apache PDFBox 3.0 (PDF), UTF-8 CSV |
| Logging & Testing | SLF4J + Logback, JUnit 5 |
| Windows Packaging | `jpackage` + WiX Toolset 3.14 |

---

## Project Architecture

```text
RestoreXPro/
├── pom.xml
├── README.md
├── docs/
│   ├── ARCHITECTURE.md
│   ├── BACKUP_AND_RECOVERY_GUIDE.md
│   ├── INSTALLATION.md
│   ├── USER_MANUAL.md
│   └── screenshots/                           # Live-rendered application screenshots
├── sample-data/
│   ├── sample-catalog.db                      # Sample SQLite catalog with verified backup
│   ├── source-documents/                      # Sample source files (md, json, csv)
│   └── sample-backups/                        # Real recoverable ZIP backup archive
└── src/
    ├── main/
    │   ├── java/com/restorexpro/
    │   │   ├── app/                           # Launcher, RestoreXProApp, AppContext
    │   │   ├── backup/                        # BackupEngine, Full/Inc/Diff, Pause/Cancel
    │   │   ├── compression/                   # ArchiveManager (streaming ZIP/Zip64)
    │   │   ├── database/                      # DatabaseManager + SQLite repositories
    │   │   ├── encryption/                    # EncryptionService (PBKDF2 + AES-256-GCM)
    │   │   ├── integrity/                     # IntegrityChecker & HashUtils (SHA-256)
    │   │   ├── notifications/                 # NotificationService & alert models
    │   │   ├── reports/                       # CSV, JSON & PDF report generation
    │   │   ├── restore/                       # RestoreEngine & conflict resolution
    │   │   ├── retention/                     # RetentionService (GFS + chain protection)
    │   │   ├── scheduler/                     # SchedulerService & schtasks.exe integration
    │   │   ├── settings/                      # AppSettings & SettingsService
    │   │   ├── storage/                       # StorageDestinationService & analytics
    │   │   ├── sync/                          # SyncEngine (One-Way/Two-Way/Mirror/Preview)
    │   │   ├── utils/                         # PatternMatcher, FormatUtils, WindowsPathUtils
    │   │   ├── versioning/                    # VersionHistoryService & FileVersion
    │   │   └── ui/                            # MainController + 10 JavaFX views
    │   └── resources/
    │       ├── db/V1__init.sql                # SQLite schema migration
    │       ├── fxml/main.fxml                 # Main application shell
    │       ├── styles/                        # dark-theme.css & light-theme.css
    │       └── logback.xml                    # Rolling file & console logging
    └── test/java/com/restorexpro/tests/       # JUnit 5 automated test suites
```

---

## Cryptographic & Integrity Design

- **Streaming Hashing**: Files are streamed in 64 KiB buffers through `MessageDigest("SHA-256")` without loading large files into RAM.
- **Authenticated Encryption (`.rxenc`)**:
  - Key derivation uses `PBKDF2WithHmacSHA256` with 120,000 iterations and a unique 16-byte random salt.
  - Files are encrypted in 1 MiB streaming chunks using `AES/GCM/NoPadding` (256-bit key, 128-bit authentication tag). Each chunk derives a unique nonce (`baseNonce XOR chunkIndex`) and authenticates `chunkIndex || isFinalChunk` as AAD to prevent tampering, reordering, or truncation.
  - Plaintext passwords are never persisted; only a salted PBKDF2-derived SHA-256 verifier is stored for password validation.

---

## Reliability & Recovery Guarantees

- **Atomic Staging**: Archives and directories are written to `.tmp` staging targets and atomically moved only upon full completion.
- **Crash Recovery**: On startup, any session left in `RUNNING` or `PAUSED` state is transitioned to `INTERRUPTED`, orphaned `.tmp` artifacts are cleaned up, and incomplete backups are never marked `COMPLETED`.
- **Retention Safety**: Retention cleanup preserves active incremental/differential dependency bases and the latest verified backup, and only removes backup artifacts — never user source files.
- **Windows Long Paths & Traversal Guards**: Extended-length `\\?\` paths and path-traversal validation (`resolveSafely`) protect file extraction and synchronization.

---

## Getting Started

### Prerequisites
- **Java 21+** (JDK 21 with JavaFX dependencies via Maven)
- **Apache Maven 3.9+**

### Run Automated Tests
```powershell
mvn test
```

### Launch the Desktop Application
```powershell
mvn javafx:run
```

### Build JAR & Stage Dependencies
```powershell
mvn package
```

---

## Building the Windows Installer (`jpackage`)

Build a standalone Windows installer (`dist/RestoreX Pro-1.0.0.exe`) with JDK 21 `jpackage` + WiX Toolset 3.14:

```powershell
mvn package
New-Item -ItemType Directory -Force -Path target\jpackage-input\libs, dist | Out-Null
Copy-Item target\restorex-pro-1.0.0.jar target\jpackage-input\
Copy-Item target\libs\*.jar target\jpackage-input\libs\

jpackage --type exe `
  --input target\jpackage-input `
  --dest dist `
  --name "RestoreX Pro" `
  --app-version 1.0.0 `
  --vendor "RestoreX Pro" `
  --description "Windows Backup, Restoration, Synchronization, and Data Protection Suite" `
  --main-jar restorex-pro-1.0.0.jar `
  --main-class com.restorexpro.app.Launcher `
  --win-dir-chooser --win-menu --win-shortcut --win-per-user-install
```

---

## Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl+1` – `Ctrl+9`, `Ctrl+0` | Switch across Overview, Backup Center, Restore Center, Sync, History, Destinations, Integrity, Scheduler, Reports, Settings |
| `Ctrl+T` | Toggle Dark / Light Theme |
| `F5` | Refresh current view |

---

## Sample Backup Data

The `sample-data/` folder contains real source documents (`sample-data/source-documents/`), a pre-seeded SQLite catalog (`sample-data/sample-catalog.db`), and a verified ZIP backup archive (`sample-data/sample-backups/`) so the catalog and archives can be inspected immediately.

---

## Documentation

- [Architecture Guide](docs/ARCHITECTURE.md)
- [Installation & Packaging Guide](docs/INSTALLATION.md)
- [User Manual](docs/USER_MANUAL.md)
- [Backup & Recovery Guide](docs/BACKUP_AND_RECOVERY_GUIDE.md)

---

## Platform Notes & Honest Limitations

- **Scheduler Execution**: Built-in schedules run while RestoreX Pro is open. If closed during a scheduled run, missed jobs are flagged at next launch according to the configured Missed-Job Policy. For unattended background execution when closed, register the schedule in Windows Task Scheduler from the **Scheduler** view (`--run-job=<jobId>`).
- **Encrypted Scheduled Jobs**: Because plaintext passwords are never stored, encrypted jobs cannot execute unattended without interactive password input.
- **Locked Files**: Exclusively locked OS/system files (without Volume Shadow Copy elevation) are safely skipped and logged rather than creating corrupted copies.
