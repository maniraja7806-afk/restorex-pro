# RestoreX Pro — User Manual

## Navigation & Keyboard Shortcuts

| View | Shortcut | Purpose |
|---|---|---|
| Overview | `Ctrl+1` | Dashboard KPIs, active transfer progress, storage charts, recent activity |
| Backup Center | `Ctrl+2` | Create/edit backup jobs, preview files, run/pause/resume/cancel backups |
| Restore Center | `Ctrl+3` | Point-in-time restoration, conflict policy, and file version history |
| File Synchronization | `Ctrl+4` | One-way, two-way, mirror, and dry-run folder synchronization |
| Backup History | `Ctrl+5` | Search sessions, inspect ZIP archive entries, acknowledge alerts |
| Storage Destinations | `Ctrl+6` | Manage internal/USB/UNC destinations, storage analytics, switch job destination |
| Integrity Checker | `Ctrl+7` | Verify archive SHA-256 integrity or compare source vs backup |
| Scheduler | `Ctrl+8` | Configure recurring schedules and Windows Task Scheduler integration |
| Reports | `Ctrl+9` | Generate and export CSV, JSON, and PDF reports |
| Settings | `Ctrl+0` | Paths, compression, encryption, retention, notifications, theme, log level |
| Toggle Dark/Light Theme | `Ctrl+T` | Switch immediately between Dark and Light themes |
| Refresh Current View | `F5` | Reload metrics and tables |

## 1. Creating & Running a Backup Job

1. Open **Backup Center** (`Ctrl+2`) and click **+ New Job**.
2. Enter a **Job Name** and select **Backup Type** (`FULL`, `INCREMENTAL`, or `DIFFERENTIAL`).
3. Click **+ Add Source Folder** to add one or more source directories.
4. Select or browse a **Destination** folder (internal drive, external USB, secondary partition, or UNC network share). RestoreX Pro validates availability, write permissions, and prevents recursive self-backup inside source folders.
5. Optionally enter **Include Patterns** (e.g., `*.docx, *.pdf`) and **Exclude Patterns** (e.g., `*.tmp, node_modules/**`).
6. Configure **ZIP Compression** (levels `0`–`9`), **AES-256-GCM Encryption** (password + confirmation), **Verify SHA-256 After Backup**, and **Retention Policy**.
7. Click **Preview & Estimate Size** to inspect matched files before running.
8. Click **Start Backup Now**. Use **Pause / Resume** or **Cancel** at any time during execution.

## 2. Restoring Files & Previous Versions

1. Open **Restore Center** (`Ctrl+3`).
2. Select a completed backup session in **Completed Backup Sessions** (or use **Search All Backups**).
   - For Incremental and Differential sessions, RestoreX Pro automatically constructs the full point-in-time snapshot across the dependency chain.
3. Choose **Restore to Original Location** or **Restore to Custom Folder**, and pick a **Conflict Policy**:
   - `ASK` (default): Prompts before touching any existing file.
   - `OVERWRITE`: Replaces existing files at target.
   - `SKIP`: Leaves existing files untouched.
   - `RENAME`: Restores alongside existing files as `filename (restored N).ext`.
4. To restore an older revision of a single file, switch to the **File Version History** tab, search by filename, compare any two versions, and click **Restore Selected Version**.

## 3. Folder Synchronization

1. Open **File Synchronization** (`Ctrl+4`).
2. Select **Source Folder**, **Target Folder**, **Mode** (`ONE_WAY`, `TWO_WAY`, `MIRROR`, or `PREVIEW_ONLY`), and **Conflict Policy** (`SKIP_CONFLICTS` recommended for safety).
3. Click **Analyze & Preview Operations** to review every proposed copy, update, deletion, or conflict before any disk writes occur.
4. Right-click any `CONFLICT` row to override its individual conflict resolution, then click **Execute Synchronization**.

## 4. Scheduling & Windows Task Scheduler

- In-app schedules execute automatically whenever RestoreX Pro is open.
- If RestoreX Pro was closed when a schedule was due, the **Missed-Job Policy** (`Run Immediately on Next Launch` or `Skip to Next Scheduled Time`) applies on startup and raises a `SCHEDULED_MISSED` alert.
- For unattended execution when the GUI is closed, click **Register in Windows Task Scheduler** to create a `schtasks.exe` entry invoking `RestoreXPro.exe --run-job=<jobId>`.
