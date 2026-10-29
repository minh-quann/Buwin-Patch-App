# Shared glass appearance policies

Facebook and Messenger use `RegularGlassAppearance`, `RegularGlassProbe`, and
`RegularGlassIcon`. One producer samples a broad blurred region (15 points), at
most once per 220 ms (producer delay 240 ms), and reads just one GPU result pixel.
The entire bar shares polarity and a 250 ms progress for both ink and glass tint.
A 0.12/0.30 luminance dead band plus 220 ms persistence filters transient content.
Ink updates in graphics layers and tint in the draw phase, outside row composition.

Touch input cancels color animation and suspends sampling. A 700 ms release hold
lets the motion settle. Results already in flight during touch
are ignored. Native artwork scanning is also gated during dragging. The appearance policy does not drive motion or lens geometry.
These are Buwin tuning values inspired by public Apple guidance, not Apple internals.

TikTok continues using the previous `AdaptiveGlassIcon` policy and the same
extension payload as before this change. The legacy implementation remains here
for that app; it is stripped from the Facebook/Messenger runtime by R8.

Each app retains its viewport, native backdrop/video producers and original
interaction component. Build identity includes these shared sources. Messenger
native Skia tests exercise shader output, hysteresis, gesture/release gating,
mounted glyph capture, and the dedicated outline artwork on API 35/37.

## Shared pill motion (Facebook/Messenger)

`LiquidPillMotion` owns travel and press/release independently. Equal native
selection echoes and stationary finger updates do not restart a spring. Each
press cancels an older release waiter; one feedback job owns width/height/pressure.
Retargeting carries position and velocity forward through Compose Animatable.
Velocity deformation uses the analytical derivative of travel, not another
underdamped spring fed from wall-clock samples of the already animated position.
The elastic press remains (X damping 0.6, Y 0.7, stiffness 250); release uses
critical damping (1.0, stiffness 250), after approaching the destination. Travel
remains damping 1.0/stiffness 1000. No tween replaces the physical response.

Run `python3 scripts/test-pill-motion.py` for 16 deterministic frame-clock cases
at 60 and 120 Hz. See [motion research](../../docs/glass-motion.md) for sources,
reasoning and verification limits. TikTok does not use this controller.
