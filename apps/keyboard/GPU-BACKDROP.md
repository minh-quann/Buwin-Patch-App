# Keyboard GPU backdrop via ADB

The patched keyboard has an optional shell helper for cross-app refraction.
It uses WindowManager/SurfaceFlinger capture with the IME SurfaceControl excluded,
transfers the HardwareBuffer over Binder and samples it with the LiquidGlass AGSL
renderer. It does not use MediaProjection, CPU bitmap readback or image encoding.

After installing the patched keyboard, run from the repository root:

```sh
./scripts/keyboard-gpu-bridge.sh emulator-5554
```

The command starts a detached host supervisor and a detached on-device shell helper.
The supervisor reconnects after emulator restarts, ADB disconnects or replacing the APK.
Enable Liquid Glass in the keyboard appearance settings. Stop both with:

```sh
./scripts/keyboard-gpu-bridge.sh emulator-5554 stop
```

After restarting the computer, run the start command again. It only serves the
installed keyboard UID; the provider accepts bridge registration only from shell/root.
No image files or network endpoints are created by this path.

Android's hidden capture APIs differ between OS releases. The implementation detects
ScreenCaptureInternal (newer versions), ScreenCapture (Android 14–16) and SurfaceControl
(older versions). Device support must be verified; do not treat this as an unprivileged,
standalone APK feature. Secure layers are not requested for capture.

## Capture only when the backdrop changes

The helper watches SurfaceFlinger layer metadata, excluding the keyboard UID and
layers outside the padded keyboard crop. New source buffers, layer movement,
geometry changes or removal request a capture. When the source stops changing,
the keyboard retains its hardware bitmap and cached RenderNode; it does not keep
capturing or invalidating the glass drawable. Hiding the keyboard stops the watcher.

Metadata is checked every 40 ms at rest and at the display interval while the source
is changing. These checks read composition metadata, not screenshot pixels. GPU
capture, HardwareBuffer transfer and AGSL refraction remain on the GPU. The first
change after idle can take roughly 40 ms to detect. A source app that continues
submitting buffers can still cause captures even if its pixels look unchanged;
damage rectangles are used when the OS supplies them. This is not pixel comparison.

Version 0.1.12 changes the helper protocol. Restart the helper after updating the
patched APK using the stop/start commands above. If metadata monitoring is unavailable,
the error is reported by the status provider; there is no continuous-capture fallback.

Measurements from the emulator are in
`build/verification/keyboard-gpu/on-demand-performance.md`.
