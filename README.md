# Minimalist Launcher

An ultra-fast, AMOLED-first Android home screen launcher built for focus, privacy, and calm.

## Features

- **Zero clutter:** Text-first home screen and app drawer with no notification badge noise.
- **Instant fuzzy search:** Typo-tolerant app lookup with haptic letter-rail scrubbing.
- **App Lock & Biometrics:** Protect sensitive apps with fingerprint, face unlock, or a salted PBKDF2/SHA-256 PIN.
- **Encrypted local backups:** Export and restore settings with AES-GCM encryption.
- **Focus Mode & DND:** Timed focus sessions with optional Do-Not-Disturb management.
- **AMOLED contrast modes:** Switch between High White (100%), Balanced Monochrome (80%), and Calm E-ink (65%).
- **100% offline & private:** Zero ads, zero analytics, zero network tracking.

## Build from source

### Prerequisites
- JDK 17
- Android SDK (compileSdk / targetSdk 35, minSdk 29)

### Debug build
```bash
./gradlew assembleDebug
```

### Release build (signed)
Create a `signing.properties` file in the project root (git-ignored):

```properties
storeFile=/path/to/your/release.keystore
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

Then run:
```bash
./gradlew assembleRelease   # APK: app/build/outputs/apk/release/app-release.apk
./gradlew bundleRelease     # AAB: app/build/outputs/bundle/release/app-release.aab
```

### Run tests
```bash
./gradlew testDebugUnitTest
```

## Privacy

Minimalist Launcher operates completely offline and collects no personal data. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for details.

## Support

Minimalist Launcher is free and open-source. If it helps you, optional donations are welcome via UPI: `raghuvaranchowdary1@ybl`

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
