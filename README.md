# RotationControl

Android utility for adding upside-down (180°) rotation through the device accelerometer.

## Build

GitHub Actions builds a debug APK on every push to `main` and on manual workflow dispatch. Download `RotationControl-debug` from the workflow run's Artifacts section.

## Permissions and behavior

The app requires the special **Modify system settings** permission. While enabled, it switches `Settings.System.ACCELEROMETER_ROTATION` off and drives `USER_ROTATION` from the accelerometer (0°, 90°, 180°, 270°). When stopped normally, it restores the previous auto-rotate setting. A persistent foreground service is used; the boot receiver resumes it after reboot if it was enabled.

Android and OEM display policies may restrict 180° rotation, and apps that lock their own orientation can ignore the requested rotation. Realme battery optimization may also stop background work; allow unrestricted background activity if needed. This is a first test build, not a guarantee of universal system-wide upside-down rotation.
