# Arun AutoClick (Android)

An Android tablet-optimized automated single-tap application that taps a user-chosen $(x, y)$ screen coordinate every $n$ minutes over third-party apps without requiring root access.

- **Minimum SDK**: Android 7.0 (API 24) — required for `AccessibilityService.dispatchGesture()`
- **Target / Compile SDK**: Android 14 (API 34)
- **Language**: Kotlin

## Features & Specification Coverage

- **Permission Onboarding & Dashboard (`MainActivity`, `PermissionHelper`)**:
  - Checks Display Over Other Apps (`SYSTEM_ALERT_WINDOW`), Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`), and Notifications (`POST_NOTIFICATIONS` on Android 13+).
  - Deep-links directly to Android Settings for missing permissions and disables **Launch Overlay** until mandatory permissions are granted and the interval is valid.
  - Responsive tablet two-pane layout (`layout-sw600dp/activity_main.xml`) and compact single-column layout (`layout/activity_main.xml`).
- **Click Interval Configuration (`IntervalValidator`, `AppPreferences`)**:
  - Validates whole-minute intervals from `1` to `1440` minutes (24 hours), rejecting zero, negative, empty, or non-numeric values inline.
  - Persists interval, options, and per-orientation `(x, y)` target coordinates across restarts.
- **Floating Target Reticle (`ReticleView`, `OverlayController`)**:
  - Draggable semi-transparent circular crosshair in Positioning Mode.
  - Switches to Click-Through Mode (`FLAG_NOT_TOUCHABLE` with Android 12+ touch-obscuring-safe opacity) when running so simulated taps pass through directly to the underlying app.
  - 200ms highlight pulse animation whenever a tap is dispatched.
- **Floating Control Widget (`view_floating_controls.xml`, `OverlayController`)**:
  - Draggable compact toolbar with >= 48dp touch targets (`52dp × 52dp` buttons) for Start/Stop, live countdown (`MM:SS` / `HH:MM:SS`), and Close (X).
- **Execution Engine & Safety Mechanisms (`ClickScheduler`, `OverlayForegroundService`, `AutoClickAccessibilityService`)**:
  - Monotonic clock (`SystemClock.elapsedRealtime()`) scheduling with zero busy-wait loops and no cumulative timer drift.
  - Configurable immediate first click (default ON), Keep Screen Awake (`FLAG_KEEP_SCREEN_ON`), and hardware Volume-key emergency stop.
  - Auto-pauses on Portrait ↔ Landscape screen rotation and screen-off (`ACTION_SCREEN_OFF`).
  - Persistent Foreground Service (`specialUse`) notification with emergency **Stop Clicking** and **Close Overlay** actions.
  - Privacy-preserving Accessibility Service (`canRetrieveWindowContent="false"`, empty event types).

## Building & Testing

```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK
.\gradlew.bat assembleDebug
```

The debug APK will be output to `app/build/outputs/apk/debug/app-debug.apk`.
