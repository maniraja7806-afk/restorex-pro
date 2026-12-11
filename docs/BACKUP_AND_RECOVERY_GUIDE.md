# RestoreX Pro — Backup & Recovery Guide

## 1. Choosing the Right Backup Strategy

| Strategy | What Is Stored | Speed & Space | Restore Behavior |
|---|---|---|---|
| **Full Backup** | Every matched file in all source folders | Largest; baseline snapshot | Self-contained single archive |
| **Incremental Backup** | Only files added or modified since the last completed backup (any type) | Fastest & smallest | RestoreX Pro reconstructs the point-in-time view from the Full baseline + subsequent Incrementals |
| **Differential Backup** | All files added or modified since the last completed **Full** backup | Moderate size; fast recovery | Combines latest Full + single Differential session |

If you run an Incremental or Differential job before a Full baseline exists, RestoreX Pro automatically executes a Full baseline first.

## 2. Encryption Best Practices

- When **AES-256-GCM Encryption** is enabled, RestoreX Pro derives a 256-bit key using `PBKDF2WithHmacSHA256` (120,000 iterations) with a unique salt and per-chunk nonce.
- **Plaintext passwords are never saved anywhere.** Only a cryptographic verifier hash is stored to catch typos before starting a backup.
- Store your encryption password in a secure password manager. If the password is lost, encrypted `.rxenc` archives cannot be decrypted.

## 3. Verifying Backups Before You Need Them

1. Open **Integrity Checker** (`Ctrl+7`).
2. Select a completed session and click **Verify Backup Archive & Hashes**.
   - RestoreX Pro opens the ZIP/encrypted container in streaming mode, validates every entry, recalculates its `SHA-256` digest, and compares it against the cataloged source digest.
3. Click **Compare Source vs Backup** to inspect drift between live files and the backup snapshot.

## 4. Removable Drives & Network Shares

- Do not assume USB drives remain mounted at the same letter or connected continuously.
- Open **Storage Destinations** (`Ctrl+6`) and click **Check All Availability** to monitor free space and online status.
- If a primary drive is unavailable or full, use **Backup Destination Switching** to repoint jobs to an alternate drive or UNC share.

## 5. Disaster Recovery & Interrupted Jobs

- **Power Loss / Crash During Backup**: Partial `.tmp` files are never promoted to completed backups. On the next launch, RestoreX Pro marks unfinished `RUNNING`/`PAUSED` sessions as `INTERRUPTED` and removes orphaned `.tmp` files.
- **Safe Restoration**: Always run **Preview Conflicts** before restoring to an active workspace, and prefer `ASK` or `RENAME` if you want zero risk of overwriting newer local edits.
- **Catalog Backup**: Back up `%USERPROFILE%\.restorexpro\restorexpro.db` periodically alongside your archives if you wish to preserve job definitions, version metadata, and integrity audit history across OS reinstalls.
