# Shared glass appearance policies

Facebook and Messenger use `RegularGlassAppearance`, `RegularGlassProbe`, and
`RegularGlassIcon`. One producer samples a broad blurred region (15 points), at
most once per 220 ms (producer delay 240 ms), and reads just one GPU result pixel.
The entire bar shares polarity and a 250 ms progress for both ink and glass tint.
A 0.12/0.30 luminance dead band plus 220 ms persistence filters transient content.
Ink updates in graphics layers and tint in the draw phase, outside row composition.

Touch input cancels color animation and suspends sampling. A 700 ms release hold
lets the unchanged native spring settle. Results already in flight during touch
are ignored. Native artwork scanning is also gated during dragging. The existing
spring/gesture/lens math is unchanged; the component only gets a surface-color hook.
These are Buwin tuning values inspired by public Apple guidance, not Apple internals.

TikTok continues using the previous `AdaptiveGlassIcon` policy and the same
extension payload as before this change. The legacy implementation remains here
for that app; it is stripped from the Facebook/Messenger runtime by R8.

Each app retains its viewport, native backdrop/video producers and original
interaction component. Build identity includes these shared sources. Messenger
native Skia tests exercise shader output, hysteresis, gesture/release gating,
mounted glyph capture, and the dedicated outline artwork on API 35/37.
