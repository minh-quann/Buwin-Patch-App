# Liquid tabs: hold anywhere without fake drag velocity

Facebook and Messenger share `GlassTabGesture`, `GlassFingerVelocity` and `NativeTabSelection` in glass-core.

The old full-row detector called `updateValue(absoluteDownPosition)` immediately on DOWN. That helper samples animated position into VelocityTracker. Spring catch-up from a distant tab consequently generated deformation velocity even for a stationary finger. Removing that call fixed taps but removed the hold-anywhere interaction.

DOWN now calls `beginPointer`: press once, seed a separate pointer tracker at the actual down coordinate and MotionEvent uptime, and animate the position to the touched location. Position animation has no velocity-sampling callback. There is no long-press timer. A stationary hold reaches the touch and stays pressed without repeatedly restarting animation.

After Compose touch slop, actual finger samples alone feed deformation velocity, normalized in the same tab-range units as before. MOVE retargets Animatable without first cancelling its job: Animatable manages interruption and preserves frame continuity. Unchanged positions do not retarget it. After 80ms without a changed finger sample, deformation velocity springs back to zero while the press remains held.

UP calls `endPointer`: settle to the nearest tab, relax velocity, release once and click the native tab once. Cancellation uses the same finish operation targeting the native selection without navigation, including a stationary hold or second pointer. New DOWN cancels the previous pending release, and stale release/programmatic animation cannot terminate or retarget a live pointer interaction. The submitted index still suppresses duplicate acknowledgement and initial mount animation.

The native acknowledgement protection from e7205aa is retained: ignore the old selected tab while awaiting the requested destination (at most 600ms), ignore superseded in-flight destinations, accept unrelated navigation, and recover if a click fails. Explicit reselection preserves the native action.

Spring damping/stiffness, press size, lens/mask transforms, artwork and the filled-content pass are unchanged. Icons crossed by the lens still fill. TikTok payload and the separate MEBIECO project are unchanged.

Verification uses the actual DampedDragAnimation with a Compose BroadcastFrameClock and Android main-looper timing on Robolectric API 35/37. It covers distant stationary hold, real pointer direction while spring catch-up moves the opposite way, idle velocity relaxation, release/cancellation, and new hold interrupting a pending release. Native host acknowledgement and existing Facebook glass regressions are also required. These checks do not certify how the rebuilt runtime feels on the physical phone; the MPP must be reapplied before testing in Messenger.

## Touch illumination

The full-row pointer owner explicitly forwards DOWN/MOVE and the finally/UP/cancel path into InteractiveHighlight.onDragStart/onDrag/onDragEnd. The glow modifier by itself only draws; attaching it without forwarding gestures leaves progress at zero. The helper also exposes these same callbacks through its original gestureModifier. The glow follows the actual pointer position while the physical pill follows its independent spring. Shader intensities, falloff, rendering order and physics parameters are unchanged. A frame-clock regression checks held illumination, movement, cancel, repress during fade, and independence from pill position/velocity. MEBIECO already forwards these callbacks and needs no additional source change for this fix.

## Shared runtime and Facebook single-frame layout repair

The active Facebook, Messenger and TikTok adapters now import DampedDragAnimation and InteractiveHighlight from app.buwin.glass. Their pointer velocity, idle relaxation, press/release ownership, glow shader and gesture inspector are compiled from shared/glass-core. Legacy vendored helpers remain for original catalog references, but no active app adapter imports them. TikTok retains its own pressed scale, theme, glyph/rendering and video/layout policies; its old full-row DOWN/velocity path is replaced by the shared held-pointer path and native acknowledgement protection.

Facebook may remeasure and lay out its native row at 56dp during a tab switch. Restoring LayoutParams to 80dp only requests a later traversal. Compose still receives 56dp in the current frame and the 24dp floating margins squeeze the capsule to 32dp. The host now restores both measured height and actual bounds synchronously before sizing Compose, anchored to the existing bottom. The regression fails on the old runtime on API 35 and 37 (80 expected, 56 actual), and checks the very first layout call without waiting for parent traversal.
