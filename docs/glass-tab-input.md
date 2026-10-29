# Liquid tabs: tap and drag ownership

Facebook and Messenger share `GlassTabGesture` and `NativeTabSelection` in glass-core.

The full-row detector previously called `updateValue(absoluteDownPosition)` immediately on DOWN. That helper samples the animated position into VelocityTracker and drives velocity-based squash/stretch. A stationary tap several tabs away therefore entered the drag deformation path. Every still-pressed sample could restart it. UP and the native selection effect could then submit the same press/release again.

A stationary tap now calls `animateToValue` on UP, as a normal tab click does in the pinned Kyant0 catalog. DOWN does not submit a drag target. Movement must exceed Compose touch slop before the drag path starts; stationary samples are ignored. A real drag still follows the finger and commits the nearest tab on UP. Cancellation returns a started drag to the native selection without navigation. The submitted tab index suppresses the duplicate native acknowledgement animation and initial mount press.

The native host records the requested destination before performClick. Pre-draw ignores the previous native selection while awaiting acknowledgement (at most 600ms). A superseded in-flight request cannot steal the newer destination. A different native destination is accepted, and a failed navigation rolls back after the deadline. Explicit reselection still invokes the native action, preserving scroll-to-top behavior.

The spring helper, damping, stiffness, velocity-based deformation formulas, mask/pill transforms, glyph artwork, and filled-content pass are unchanged. Icons crossed by the lens still fill. TikTok payload and the separate MEBIECO project are unchanged in this release.

Verification: Messenger Robolectric API 35/37 tests cover touch slop, stationary samples, reversal, delayed/failed acknowledgements, superseded requests and the real NativeLiquidTabs Host with an asynchronous native click. Existing Facebook glass regressions remain required. ADB reproduced the old behavior on the Honor phone and captured a comparison video. These tests do not establish how the rebuilt patch feels on the phone: the MPP must be reapplied before checking the new runtime in Messenger.
