# Pill motion research and integration

Scope: Facebook and Messenger. TikTok stays byte-identical in this local bundle.
The reported symptom is residual shape oscillation after arriving at a tab,
rather than slow frame rendering. Deformation during travel is intentional.

## Public Apple reference

- [Meet Liquid Glass, WWDC25](https://developer.apple.com/videos/play/wwdc2025/219/):
  material flexes and responds to input. This is design guidance, not a spring solver listing.
- [Build a UIKit app with the new design](https://developer.apple.com/videos/play/wwdc2025/284/):
  public integration uses `UIGlassEffect` on `UIVisualEffectView`; the system owns
  rendering and interaction. These examples do not expose the tab pill's internal
  physical model, constants, damping or shader implementation.
- [Animate with springs, WWDC23](https://developer.apple.com/videos/play/wwdc2023/10158/):
  continuous position and velocity matter when interrupting and retargeting.
  Smooth, non-ringing motion is compatible with using a physical spring.

We inspected the public examples/guidance; we do not have Apple's private Liquid
Glass solver source. Buwin's constants below are our tuning, not Apple's constants.

## Compose and Kyant0 comparison

- [Animatable](https://developer.android.com/reference/kotlin/androidx/compose/animation/core/Animatable):
  a new `animateTo` replaces the in-flight animation, using current value and
  velocity. Cancelling its Job resets velocity, so externally replaced feedback
  jobs explicitly carry derivatives into their replacement.
- [Compose animation testing](https://developer.android.com/develop/ui/compose/animation/testing):
  deterministic clock stepping reveals intermediate states, rather than only
  asserting the eventual endpoint.
- [Kyant0 DampedDragAnimation](https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt)
  and [example tab component](https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt).
  The upstream utilities are catalog examples; the library itself supplies backdrop
  effects, while apps own high-level controls. Our vendored snapshots remain intact.

The inherited demo helper launches press/release tasks on an outer scope; its
MutatorMutex does not own those tasks. Our full-row pointer adapter also calls
`animateToValue` on finger-up, then selected-state synchronization calls it again,
then `finally` calls release again. The helper re-presses even for an identical
selection. That integration can excite the shape repeatedly.

The helper additionally estimates velocity from already spring-filtered position
using wall-clock timestamps, then launches another spring toward that velocity on
every animation frame. The resulting residual oscillator also drives width and
height. These are code-level mechanisms consistent with the reported wobble;
we have not claimed a newly patched physical-device reproduction or frame trace.

## Change

The shared controller publishes its destination synchronously. Identical targets
are no-ops; a newer touch cancels the older pending release. One replaceable job
owns pressure, width and height. Travel uses `Animatable.velocity` directly.
There is no wall-clock derivative estimator or extra velocity spring. Motion is
read in the existing draw/layer phases, without extra per-icon animation producers.

Travel remains damping 1.0/stiffness 1000. Press expansion remains X damping 0.6,
Y damping 0.7/stiffness 250, with pressed scale 1.45. Once near the destination,
release uses damping 1.0/stiffness 250: retain the soft movement but dissipate the
shape's energy without repeated overshoot. Interrupted travel and feedback retain
momentum. The old unreachable callback-based drag/offset code was removed from
the active component; its full-row pointer adapter already owns gestures.

This addresses animation ownership and physical response, not just rendering cost.
No GPU/luminance optimization is presented as a fix for shape oscillation. Native
backdrop/video capture, lens optics, floating placement and icon artwork are retained.

## Verification

`python3 scripts/test-pill-motion.py`: 8 deterministic scenarios at both 60/120 Hz
(16 cases): idle startup, far-tab release without repeated expansion, settled native
echoes, frame-by-frame echo trajectory equality during travel, new touch cancelling
an old release, rapid reversal, stationary finger updates, and momentum continuity.
Tests use real Compose Animatable and BroadcastFrameClock, not an alternate solver.
The runtime versions match the local extension builder (Compose 1.12.0).

Both app extensions build successfully; 36 Messenger tests (API 35/37) and 135
Facebook glass tests pass. The bundle check must still confirm 495 patches and 9
extension streams, with all non-Facebook/Messenger payloads byte-identical.

No APK is installed as part of this change. After repatching, check Chat to Menu,
reverse direction, quick repeated taps, long press/drag, and interruption mid-flight
on the real phone. These checks assess visual feel beyond the deterministic tests.
