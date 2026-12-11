# RestoreX Pro — System Architecture

## 1. Module Structure

RestoreX Pro follows a layered, modular Java 21 package layout under `com.restorexpro`:

| Package | Responsibility |
|---|---|
| `app` | Application bootstrap (`Launcher`, `RestoreXProApp`), headless CLI job runner (`--run-job=<id>`), and `AppContext` DI wiring |
| `ui` | JavaFX shell (`MainController`, `main.fxml`), 10 feature views, Dark/Light CSS themes, dialogs, and keyboard shortcuts |
| `backup` | `BackupEngine`, `BackupJob`, `BackupSession`, `BackupExecutionHandle` (pause/resume/cancel), Full/Incremental/Differential logic |
| `restore` | `RestoreEngine`, point-in-time cumulative snapshot reconstruction, conflict detection (`ASK`/`OVERWRITE`/`SKIP`/`RENAME`) |
| `sync` | `SyncEngine`, `SyncPlan`, `SyncMode` (One-Way, Two-Way, Mirror, Preview), SHA-256 + timestamp conflict detection |
| `versioning` | `VersionHistoryService`, `FileVersion`, version timeline queries, comparison metadata, max-version cleanup |
| `integrity` | `HashUtils` (streaming SHA-256) and `IntegrityChecker` (archive/hash validation and source-vs-backup comparison) |
| `encryption` | `EncryptionService` (PBKDF2WithHmacSHA256 + chunked AES-256-GCM streaming container `.rxenc`) |
| `compression` | `ArchiveManager` (Apache Commons Compress streaming ZIP + Zip64 + selective extraction) |
| `scheduler` | `SchedulerService`, in-app `ScheduledExecutorService`, missed-job recovery, and Windows `schtasks.exe` integration |
| `storage` | `StorageDestinationService`, Windows drive/USB/UNC detection, availability & free-space validation, storage analytics |
| `retention` | `RetentionService`, GFS policy evaluation, chain-dependency preservation, cleanup preview, source-safe deletion |
| `reports` | `ReportService` generating 7 report categories with CSV, JSON (Jackson), and PDF (PDFBox) export |
| `database` | `DatabaseManager` (SQLite WAL + foreign keys + versioned migrations) and repository classes |
| `notifications` | `NotificationService`, severity filtering, live listener dispatch, and acknowledgment persistence |
| `settings` | `AppSettings` and `SettingsService` backed by SQLite `app_settings` |
| `utils` | `FormatUtils`, `PatternMatcher` (glob filtering), and `WindowsPathUtils` (`\\?\` long paths, UNC detection, zip-slip guard) |

## 2. Database Architecture (`SQLite`)

The catalog database lives at `%USERPROFILE%\.restorexpro\restorexpro.db` (configured with `PRAGMA foreign_keys = ON`, `PRAGMA journal_mode = WAL`, and `PRAGMA busy_timeout = 5000`). Large binary backup payloads stay outside SQLite in destination folders or archives.

Schema migrations are tracked in `schema_migrations` and executed transactionally from `src/main/resources/db/V1__init.sql`:
- `storage_destinations`
- `backup_jobs`
- `backup_sessions`
- `file_metadata`
- `file_versions`
- `schedules`
- `restore_history`
- `sync_history`
- `integrity_reports`
- `notifications`
- `app_settings`

## 3. Cryptographic & Integrity Design

- **Hashing**: All files are hashed using streaming `SHA-256` with 64 KiB buffers.
- **Encryption (`.rxenc` format)**:
  - Key derivation: `PBKDF2WithHmacSHA256` (120,000 iterations, 256-bit AES key, unique 16-byte random salt per archive).
  - Authenticated encryption: `AES/GCM/NoPadding` (128-bit authentication tag) applied in 1 MiB streaming chunks. Each chunk uses a deterministic derived nonce (`baseNonce XOR chunkIndex`) and Additional Authenticated Data (`chunkIndex || isFinalChunk`) to prevent reordering or truncation attacks without loading large archives into RAM.
  - Password verification: Stores only a salted PBKDF2-derived SHA-256 verifier (`encryption_salt`, `encryption_verifier`) on the job—never plaintext passwords.

## 4. Reliability & Crash Recovery

1. **Staging & Atomic Finalization**: Backups write to `.tmp` files/folders and are only moved to their final artifact path after completion.
2. **Startup Recovery**: `BackupEngine.recoverInterruptedSessions()` inspects `RUNNING`/`PAUSED` rows at startup, deletes orphaned `.tmp` artifacts, and transitions incomplete sessions to `INTERRUPTED` so they are never mistaken for valid backups.
3. **Retention Chain Safety**: `RetentionService` traces `base_session_id` links so an incremental or differential base session is never purged while dependent sessions remain retained.
