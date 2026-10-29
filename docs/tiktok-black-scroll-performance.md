# TikTok black-background scrolling

The user reports ordinary video swipes are smooth with Liquid Glass off and stutter with it enabled in black background mode. A short physical-device sample with glass enabled recorded 8/51 missed-deadline frames (15.69%); it is a diagnostic baseline, not a controlled performance comparison.

NativeLiquidTabs previously invalidated player discovery on every OnScrollChanged callback, then walked up to 1,600 UI views during snapshot even though the black background does not sample pixels. NativeGlassPlayerIndex now reuses the producer list in black mode while checking visibility and screen geometry on each selection. Layout invalidates the index; detached producers force rediscovery. Discovery includes hidden/preloaded players so alpha-only transitions are not missed. Source discovery can still select the incoming page or LIVE surface. Other background modes retain fresh discovery.

No sampling FPS cap, resolution reduction, video viewport/crop change, rendering-effect change or shared gesture/physics change is included. Closing the host releases index references. API 35/37 tests check scroll selection without rewalking unchanged UI, newly attached producers, hidden preload activation, geometry updates and non-cached mode, and cleanup. This does not establish that every cause of scrolling jank is fixed; the rebuilt runtime needs a physical A/B swipe comparison.

## Trace investigation after the first optimization

The installed TikTok APK was pulled and confirmed to contain NativeGlassPlayerIndex. Six swipe attempts were captured with atrace (gfx/view/dalvik/sched/freq/binder) and gfxinfo. The sampled process rendered 1,662 frames, with 170 missed deadlines (10.23%); p95 32 ms, p99 48 ms. This trace is diagnostic rather than a matched glass-on/off benchmark: the phone was also used interactively during investigation. Raw files stay in the local work directory.

Trace parsing found 210 RenderProxy#copyHWBitmapInto readbacks on the main thread (233 ms total), 210 RenderThread copyImageInto operations, and about 951 ms in postAndWait. The shared AdaptiveGlassIcon implementation samples a 1-pixel GPU layer and copies HARDWARE bitmap data to CPU every 100 ms per tab. Even a 1-pixel result requires a GPU synchronization/readback; a black background does not require these measurements.

NativeLiquidTabs now publishes the already-known black-backdrop state to composition and passes fixed white ink for that opaque source, retaining active accent overrides. The existing AdaptiveGlassIcon accent path performs no luminance coroutine or hidden probe rendering. Non-black/LIVE retain their adaptive behavior; the moving lens, blur/refraction, fade, full-resolution player and crop are unchanged. Black mode transitions invalidate this policy through Compose state instead of leaving a stale sampler active. No frame cap or resolution reduction is used. New APK performance still requires measurement after patch/install.

## Follow-up measurement and pre-draw work

After the user reported improved scrolling, a new six-swipe capture on the current APK recorded 7/206 missed-deadline frames (3.40%), p95 19 ms and p99 36 ms. The trace contains no 1-pixel GPU readback operations. Different feed content and interactive phone use mean these two samples are not a controlled before/after benchmark. Renderer stop/start and thread-list lock contention also appear in this trace and should not be attributed automatically to glass.

The remaining low-risk adapter optimization removes duplicate full sync calls from native prepare/fade hooks. Those hooks now only suppress duplicate native tab alpha, while onPreDraw still refreshes accent, badges, glyph state and selection before drawing. An icon subtree is resolved once per tab per sync and shared between badge geometry and artwork checks. Initial mount still synchronizes once. This changes neither animation parameters nor rendering effects, does not throttle source frames and preserves late native-alpha suppression after pre-draw. A new APK swipe profile is still needed to quantify this further optimization.
