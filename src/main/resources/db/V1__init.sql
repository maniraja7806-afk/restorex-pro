CREATE TABLE IF NOT EXISTS storage_destinations (
    id TEXT PRIMARY KEY,
    label TEXT NOT NULL,
    path TEXT NOT NULL UNIQUE,
    destination_type TEXT NOT NULL,
    last_available INTEGER NOT NULL DEFAULT 1,
    total_bytes INTEGER NOT NULL DEFAULT 0,
    free_bytes INTEGER NOT NULL DEFAULT 0,
    last_checked_at INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS backup_jobs (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    source_paths_json TEXT NOT NULL,
    destination_id TEXT,
    destination_path TEXT NOT NULL,
    backup_type TEXT NOT NULL,
    include_patterns TEXT,
    exclude_patterns TEXT,
    compression_enabled INTEGER NOT NULL DEFAULT 1,
    compression_level INTEGER NOT NULL DEFAULT 6,
    encryption_enabled INTEGER NOT NULL DEFAULT 0,
    encryption_salt TEXT,
    encryption_verifier TEXT,
    retention_policy_json TEXT,
    verify_after_backup INTEGER NOT NULL DEFAULT 1,
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    last_run_at INTEGER DEFAULT 0,
    last_status TEXT DEFAULT 'NEVER_RUN'
);

CREATE TABLE IF NOT EXISTS backup_sessions (
    id TEXT PRIMARY KEY,
    job_id TEXT NOT NULL,
    job_name TEXT NOT NULL,
    backup_type TEXT NOT NULL,
    base_session_id TEXT,
    status TEXT NOT NULL,
    destination_path TEXT NOT NULL,
    artifact_path TEXT,
    is_compressed INTEGER NOT NULL DEFAULT 1,
    is_encrypted INTEGER NOT NULL DEFAULT 0,
    encryption_salt TEXT,
    encryption_nonce TEXT,
    total_files INTEGER NOT NULL DEFAULT 0,
    processed_files INTEGER NOT NULL DEFAULT 0,
    skipped_files INTEGER NOT NULL DEFAULT 0,
    failed_files INTEGER NOT NULL DEFAULT 0,
    total_bytes INTEGER NOT NULL DEFAULT 0,
    stored_bytes INTEGER NOT NULL DEFAULT 0,
    manifest_hash TEXT,
    verified INTEGER NOT NULL DEFAULT 0,
    last_verified_at INTEGER DEFAULT 0,
    started_at INTEGER NOT NULL,
    completed_at INTEGER DEFAULT 0,
    error_message TEXT,
    FOREIGN KEY (job_id) REFERENCES backup_jobs(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS file_metadata (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL,
    job_id TEXT NOT NULL,
    source_root TEXT NOT NULL,
    relative_path TEXT NOT NULL,
    file_name TEXT NOT NULL,
    file_extension TEXT NOT NULL,
    file_size INTEGER NOT NULL,
    last_modified_ms INTEGER NOT NULL,
    sha256_hash TEXT NOT NULL,
    entry_path TEXT NOT NULL,
    change_type TEXT NOT NULL,
    backed_up_at INTEGER NOT NULL,
    FOREIGN KEY (session_id) REFERENCES backup_sessions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS file_versions (
    id TEXT PRIMARY KEY,
    job_id TEXT NOT NULL,
    session_id TEXT NOT NULL,
    source_root TEXT NOT NULL,
    relative_path TEXT NOT NULL,
    version_number INTEGER NOT NULL,
    file_size INTEGER NOT NULL,
    last_modified_ms INTEGER NOT NULL,
    sha256_hash TEXT NOT NULL,
    entry_path TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    FOREIGN KEY (session_id) REFERENCES backup_sessions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS schedules (
    id TEXT PRIMARY KEY,
    job_id TEXT NOT NULL,
    job_name TEXT NOT NULL,
    frequency TEXT NOT NULL,
    days_of_week TEXT,
    day_of_month INTEGER DEFAULT 1,
    interval_minutes INTEGER DEFAULT 60,
    start_time TEXT NOT NULL,
    run_date TEXT,
    enabled INTEGER NOT NULL DEFAULT 1,
    missed_policy TEXT NOT NULL DEFAULT 'RUN_IMMEDIATELY',
    windows_task_name TEXT,
    last_run_at INTEGER DEFAULT 0,
    next_run_at INTEGER DEFAULT 0,
    last_status TEXT DEFAULT 'PENDING',
    created_at INTEGER NOT NULL,
    FOREIGN KEY (job_id) REFERENCES backup_jobs(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS restore_history (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL,
    job_name TEXT NOT NULL,
    target_path TEXT NOT NULL,
    restore_to_original INTEGER NOT NULL DEFAULT 0,
    conflict_policy TEXT NOT NULL,
    files_restored INTEGER NOT NULL DEFAULT 0,
    files_skipped INTEGER NOT NULL DEFAULT 0,
    files_renamed INTEGER NOT NULL DEFAULT 0,
    files_failed INTEGER NOT NULL DEFAULT 0,
    bytes_restored INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL,
    started_at INTEGER NOT NULL,
    completed_at INTEGER NOT NULL,
    details TEXT
);

CREATE TABLE IF NOT EXISTS sync_history (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    source_path TEXT NOT NULL,
    target_path TEXT NOT NULL,
    sync_mode TEXT NOT NULL,
    exclude_patterns TEXT,
    files_copied INTEGER NOT NULL DEFAULT 0,
    files_updated INTEGER NOT NULL DEFAULT 0,
    files_deleted INTEGER NOT NULL DEFAULT 0,
    conflicts_detected INTEGER NOT NULL DEFAULT 0,
    conflicts_unresolved INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL,
    started_at INTEGER NOT NULL,
    completed_at INTEGER NOT NULL,
    details TEXT
);

CREATE TABLE IF NOT EXISTS integrity_reports (
    id TEXT PRIMARY KEY,
    session_id TEXT NOT NULL,
    job_name TEXT NOT NULL,
    check_type TEXT NOT NULL,
    total_checked INTEGER NOT NULL DEFAULT 0,
    valid_count INTEGER NOT NULL DEFAULT 0,
    missing_count INTEGER NOT NULL DEFAULT 0,
    modified_count INTEGER NOT NULL DEFAULT 0,
    corrupted_count INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL,
    checked_at INTEGER NOT NULL,
    summary_json TEXT
);

CREATE TABLE IF NOT EXISTS notifications (
    id TEXT PRIMARY KEY,
    type TEXT NOT NULL,
    severity TEXT NOT NULL,
    title TEXT NOT NULL,
    message TEXT NOT NULL,
    acknowledged INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS app_settings (
    setting_key TEXT PRIMARY KEY,
    setting_value TEXT NOT NULL,
    updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sessions_job_id ON backup_sessions(job_id, started_at DESC);
CREATE INDEX IF NOT EXISTS idx_file_meta_session ON file_metadata(session_id);
CREATE INDEX IF NOT EXISTS idx_file_meta_job_path ON file_metadata(job_id, relative_path);
CREATE INDEX IF NOT EXISTS idx_file_versions_job_path ON file_versions(job_id, relative_path, version_number DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_created ON notifications(created_at DESC);
