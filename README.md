# Minecraft Bedrock Backup (Android)

Native Android starter project (Java, Storage Access Framework).

## Build
The repository includes a GitHub Actions workflow. Open **Actions → Build Android APK → Run workflow**. When the run succeeds, download the `Minecraft-Bedrock-Backup-debug` artifact and extract the APK.

## Features in this starter
- User-selected document tree with persistent SAF permissions.
- Recursive scan of the selected tree.
- ZIP export with selected content categories.
- ZIP restore into a selected destination tree.
- No broad storage permission and no root required.

## Android storage limitation
Android does not let an ordinary app read another app's private data directory. The app cannot silently inspect Minecraft's private `Android/data` or internal sandbox. Select an accessible Minecraft folder or use Minecraft's own Export feature.

SAF providers vary. This is an early test build: category detection is path-based, and restore/collision handling needs broader device testing. Player settings are not guaranteed to be exportable; app-private preferences are not.
