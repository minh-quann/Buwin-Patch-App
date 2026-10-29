# Shared glass icon core

`AdaptiveGlassIcon` colors a native bitmap mask using the existing Kyant backdrop.
An explicit accent bypasses adaptive rendering. Otherwise AGSL chooses black or
white from local linear-sRGB luminance on Android 13+, with a RenderEffect fallback
on Android 12. Each glyph uses one ink color from five blurred backdrop samples;
its alpha mask is isolated in an offscreen layer. Badges are drawn outside that mask.

The three app builders compile the same source into their own extension DEX.
Apps retain their own viewport, touch handling, video capture, glass capsule,
native artwork, settings, and special artwork such as TikTok's create button.
Build identity hashes include this directory. Native Skia tests in Messenger
exercise shader output and the Messenger capture regressions on API 35 and 37.
