# Privacy Policy — Minimalist Launcher

**Last updated:** December 2026

Minimalist Launcher (`com.minimalist.launcher`) is designed to be completely offline and private.

## Data Collection & Sharing

- **No data is collected.** The app does not contain analytics SDKs, crash reporters, advertising networks, or remote tracking endpoints.
- **No data is shared.** Nothing leaves your device.

## Permissions Used

| Permission | Purpose |
| :--- | :--- |
| **Usage Access (`PACKAGE_USAGE_STATS`)** *(optional)* | Used exclusively on-device to suggest recently or frequently used apps. Usage statistics never leave your device. |
| **Foreground Service (`FOREGROUND_SERVICE_SPECIAL_USE`)** | Keeps user-started Focus Mode countdown timers active with pause/cancel notification controls. |
| **Biometric / Fingerprint** | Used to unlock apps protected by App Lock via Android's hardware-backed biometric prompt. |

## Local Storage & Security

- App preferences, focus timers, and habit signals are stored locally on your device.
- App Lock PINs are salted and hashed with PBKDF2/SHA-256.
- Optional backups are encrypted locally with AES-GCM.

## Data Deletion

Because no data is stored on external servers, uninstalling the app or clearing app storage in Android Settings permanently deletes all local data.

## Contact

For questions or privacy concerns, please open an issue in this repository.
