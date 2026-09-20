# Google Play Store Release & Publishing Guide

**Target Artifact:** `app/build/outputs/bundle/release/app-release.aab` (~4.3 MB)  
**Package:** `com.minimalist.launcher`  
**Current Version:** 2.0 (Version Code: 7)  
**Compile / Target SDK:** 35 (Android 15 Ready)

---

## 1. Google Play Console Upload Steps

1. Sign in to the [Google Play Console](https://play.google.com/console).
2. Select **Minimalist** (or click **Create app** if creating for the first time:
   - App name: `Minimalist`
   - Default language: `English (United States)`
   - App or game: `App`
   - Free or paid: `Free`).
3. Navigate to **Release > Production** (or **Testing > Internal testing** / **Closed testing** first).
4. Click **Create new release**.
5. Upload `app/build/outputs/bundle/release/app-release.aab`.
6. Add the release notes (see below) and click **Next** > **Save and publish**.

---

## 2. Release Notes / Changelog

```text
• Biometric Unlock: Unlock protected apps with Fingerprint or Face Recognition alongside PIN fallback.
• In-App Quick Shortcuts: Long-press any app in Home or Drawer to jump straight to deep shortcuts.
• AMOLED Contrast Modes: Switch between High White (100%), Balanced Monochrome (80%), and Calm E-ink (65%) levels.
• Smart Context Predictions: Private on-device app suggestions tailored to your morning, workday, and night habits.
• 120Hz Gesture Navigation: Ergonomic letter scrubber with tactile haptic clicks and sub-millisecond search responsiveness.
• 100% Offline & Private: Zero trackers, zero network analytics, hardware-backed crypto lock.
```

---

## 3. Play Store Policy & Sensitive Permissions Declarations

### A. Default Home / Launcher Role
- **Category:** Core App Functionality
- **Declaration:** Minimalist Launcher is an Android Home replacement app that organizes, searches, and launches installed user applications.

### B. Special Use Foreground Service (`FOREGROUND_SERVICE_SPECIAL_USE`)
- **Service Name:** `com.minimalist.launcher.focus.FocusService`
- **Justification to Enter:**  
  *"User-started focus countdown with ongoing notification pause and cancel controls; maintains elapsed timer and optional app-owned DND rule while focusing."*
- **User Facing Value:** Keeps focus sessions active across process death and manages device Do-Not-Disturb modes until the user-defined timer expires.

### C. Usage Access (`PACKAGE_USAGE_STATS`)
- **Declaration:** Optional digital wellbeing feature used exclusively on-device to derive recently used and habit-based app suggestions.
- **Privacy Note:** No usage statistics or app packages ever leave the user's device.

---

## 4. Google Play Data Safety Form

| Section | Declaration | Details |
| :--- | :--- | :--- |
| **Data Collection** | **No data collected** | The app functions completely offline without remote network endpoints. |
| **Data Sharing** | **No data shared** | Zero telemetry, zero analytics SDKs, zero 3rd party ads. |
| **Security Practices** | **Encrypted in transit & at rest** | App-lock PINs are salted and hashed with PBKDF2/SHA-256; encrypted backups use AES-GCM. |
| **Deletion Request** | **Not applicable** | No user data is stored on remote servers; uninstalling or clearing app data wipes all local preferences. |

---

## 5. Store Listing Metadata

- **App Title:** Minimalist Launcher: Focus & Calm
- **Short Description (80 chars):** Ultra-fast AMOLED home launcher designed for focus, privacy, and calm.
- **Full Description:**
```text
Reclaim your focus and time with Minimalist Launcher — a clean, distraction-free, AMOLED-first home screen engineered for intentional smartphone use.

KEY FEATURES:
• Zero Clutter: Text-first design, hiding notification badge anxiety and visual noise.
• App Lock & Biometrics: Protect sensitive apps with fingerprint, face unlock, or PIN.
• Fast Search with Fuzzy Match: Find apps in one tap with instantaneous typo-tolerant search.
• Deep App Shortcuts: Long-press apps to trigger quick actions directly from your home screen.
• Ergonomic Navigation: Tactile letter rail scrubber designed for single-handed reach on large screens.
• Focus Mode & DND: Timed sessions with automated Do-Not-Disturb integration.
• AMOLED Contrast Tuning: Choose between High Contrast, Balanced Monochrome, or Calm E-ink contrast modes.
• Pure Privacy: Completely offline. No ads, no tracking, no data collection.
```
