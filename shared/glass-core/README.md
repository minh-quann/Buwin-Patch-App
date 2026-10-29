# Shared glass icon core

`AdaptiveGlassIcon` colors a native bitmap mask using the existing Kyant backdrop.
An explicit accent bypasses adaptive rendering. Otherwise AGSL chooses black or
white from local linear-sRGB luminance on Android 13+, with a RenderEffect fallback
on Android 12. Each glyph uses one ink color from five blurred backdrop samples.
Only one processed GPU pixel is read asynchronously per tab, at most ten times a
second, with one request in flight shared by its normal and active artwork passes.
The visible image uses `animateColorAsState` with a 300 ms tween. New scene colors
retarget the running animation; failed/transparent samples retain the previous ink.
The full scene/video is never copied to the CPU for color selection. Badges remain
outside the icon tint. Explicit accents also transition smoothly.

The three app builders compile the same source into their own extension DEX.
Apps retain their own viewport, touch handling, video capture, glass capsule,
native artwork, settings, and special artwork such as TikTok's create button.
Build identity hashes include this directory. Native Skia tests in Messenger
exercise shader output, the sampler budget, outline/filled mask selection, and the
Messenger capture regressions on API 35 and 37.
