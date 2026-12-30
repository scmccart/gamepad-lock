# Gamepad Lock

An offline Android 12+ (API 31+) lock screen bridge for gaming handhelds that lets you unlock your **real Android PIN** using a gamepad button combo.

Designed around devices like the **KONKR Pocket Block** (Android 12, 960×720 4:3, no analog sticks) and **AYN Thor** (Android 13, dual AMOLED 1920×1080 + 1240×1080), while keeping Android's hardware-backed PIN security intact.

## How It Works

- **Accessibility Service Bridge:** Displays a minimal OLED-black lock screen (`showWhenLocked="true"`) over Android's keyguard, intercepts gamepad input **only while the lock screen is visible**, and enters your Android PIN on the SystemUI keypad after your combo matches.
- **No plaintext secrets:**
  - Your gamepad combo (4–12 presses using D-pad, ABXY, L1/R1, L2/R2, Start/Select, or L3/R3) is hashed with `PBKDF2WithHmacSHA256` (10,000 iterations, random 16-byte salt, constant-time verification).
  - Your Android PIN is encrypted locally with an **Android Keystore** `AES/GCM/NoPadding` 256-bit key and decrypted only into a `CharArray` that is zeroed immediately after use.
  - **No `INTERNET` permission** and `android:allowBackup="false"`.
- **Smart PIN Entry + Calibration Fallback:** Matches SystemUI PIN pad nodes by View ID and semantics (`AUTO`, `NODE_CLICK`, `NODE_BOUNDS_TAP`, `CALIBRATED_COORDINATES`). Includes a 2-stage Accessibility calibration overlay for devices whose SystemUI hides keypad nodes (non-blocking swipe-up pill → touch-intercepting slim auto-docking bar).
- **Opaque Pass-Through Unlock Curtain:** Optionally hides the Android PIN keypad behind a solid black `"Unlocking…"` overlay (`TYPE_ACCESSIBILITY_OVERLAY`, `FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE`) while keys are entered underneath, with automatic safety timeouts so it can never get stuck.
- **Dual-Screen OLED Cover:** Attaches a dim black clock `Presentation` on secondary displays (such as the AYN Thor's lower screen) while locked.
- **Safe Retry Policy:** 4-second idle buffer reset, 10-second cooldown after 5 failed combo attempts, system PIN fallback after 10 failed attempts, and never auto-retries entering your Android PIN twice in one attempt.

## Android Caveats

- **Cold reboot (Before First Unlock):** After a full reboot, Android requires entering your PIN once by hand before third-party Accessibility services can start.
- **Android 13+ sideloaded APKs:** If the Accessibility toggle is greyed out, open **App Info → `⋮` → Allow restricted settings** first.
- **Android 12 low-RAM / Android Go devices:** Android disables the **Display Over Other Apps** setting on `ro.config.low_ram=true` devices (like the Pocket Block). Gamepad Lock detects this automatically and does not require it—the Accessibility Service handles both locking and overlays.

## Build & Install

Requires **JDK 17** and the **Android SDK** (API 36 platform installed; `minSdk = 31`).

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Quick Setup

1. Open **Gamepad Lock** and enable **GamepadLock PIN Bridge** under **Accessibility Service**.
   - On Android 13+, tap **App Info → `⋮` → Allow restricted settings** first if needed.
2. Grant **Unrestricted Battery** (and **Display Over Other Apps** if your device allows it).
3. Record a 4–12 button **Gamepad Combo** (supports Xbox and Nintendo face-button labels).
4. Save your **Android PIN** (toggle **Press Enter after digits** off if your device auto-confirms).
5. *(Optional fallback)* Run **Calibrate PIN Pad**: wake the device, swipe up to your PIN pad, tap **Start**, and tap `1–9`, `0`, and `Enter` (or **Skip**).
6. Flip the top **Gamepad Lock** switch **ON** and test with **Lock & Test**.

## Project Layout

- `app/src/main/java/com/gamepadlock/app/core/` — Pure Kotlin domain logic (button model, PBKDF2 hashing, combo state machine, axis hysteresis/dedup, SystemUI node matching, calibration serialization).
- `app/src/main/java/com/gamepadlock/app/data/` — Android Keystore AES-GCM cipher and settings repository.
- `app/src/main/java/com/gamepadlock/app/input/` — Android `KeyEvent`/`MotionEvent` normalizer.
- `app/src/main/java/com/gamepadlock/app/service/` — Accessibility Service, PIN automation engine, 2-stage calibration overlay, pass-through unlock curtain, dual-screen OLED cover, and session bridge.
- `app/src/main/java/com/gamepadlock/app/ui/` — Jetpack Compose setup screen, lock screen UI, and dark OLED theme.
- `app/src/test/java/com/gamepadlock/app/core/` — JVM unit tests for the core domain.
