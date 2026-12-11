# RestoreX Pro — Installation & Packaging Guide

## 1. System Requirements

- **Operating System**: Windows 10 or Windows 11 (64-bit)
- **For Running from Source / Maven**:
  - JDK 21+ (Eclipse Temurin OpenJDK 21 recommended, with `jpackage` included)
  - Apache Maven 3.9+
- **For Building Windows Installers**:
  - WiX Toolset 3.14 (`candle.exe`, `light.exe` on `PATH`)

## 2. Installing via Windows Installer (`jpackage`)

A standalone Windows installer (`RestoreX Pro-1.0.0.exe`) is built in `dist/`:

1. Double-click `dist\RestoreX Pro-1.0.0.exe`.
2. Choose an installation folder (per-user installation is enabled by default; administrator elevation is not required).
3. Launch **RestoreX Pro** from the Start Menu or Desktop shortcut.

No separate Java runtime installation is required on target machines when using the `jpackage` installer.

## 3. Building & Running from Source

```powershell
# 1. Run automated unit & integration tests
mvn test

# 2. Run the JavaFX application directly
mvn javafx:run

# 3. Package JAR and runtime dependencies (target/restorex-pro-1.0.0.jar + target/libs/)
mvn package
```

## 4. Generating the Windows `.exe` Installer

```powershell
# Stage main JAR and runtime dependencies
New-Item -ItemType Directory -Force -Path target\jpackage-input\libs, dist | Out-Null
Copy-Item target\restorex-pro-1.0.0.jar target\jpackage-input\
Copy-Item target\libs\*.jar target\jpackage-input\libs\

# Ensure WiX 3.14 is on PATH, then package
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

## 5. Application Data Locations

- **SQLite Catalog & Settings**: `%USERPROFILE%\.restorexpro\restorexpro.db`
- **Rolling Logs**: `%USERPROFILE%\.restorexpro\logs\restorexpro.log`
- **Default Staging Temp Dir**: `%USERPROFILE%\.restorexpro\temp` (configurable in Settings)
- **Default Backup Destination**: `%USERPROFILE%\RestoreXProBackups` (configurable in Settings)
