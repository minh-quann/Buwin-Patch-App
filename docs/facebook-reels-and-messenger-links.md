# Facebook Reels viewport and Messenger Facebook links

## Reels

The native Reels RecyclerView uses a page stride shorter than the outer ViewPager. Clearing its footer reserve and adding generic feed padding exposes the preloaded next page below the current reel. NativeReelsViewport detects the Reels list by its recycler, decoder and action rail, preserves the native footer reserve and clips the viewport to the native page area. Generic feed padding no longer applies to this list.

Only the current portrait SurfaceView/TextureView decoder is enlarged to cover the top inset. The page, list, header, captions and gestures retain their own geometry. Portrait video keeps its aspect ratio and its lower edge; landscape or large letterbox gaps are left native. Caption/action controls and the separate paused seek panel each move as a single group above the floating bar. Saved transforms, clipping and status-bar contrast/color are restored when leaving Reels. Native decoder buffers and hidden SurfaceControl APIs are not changed.

Three regression scenarios on API 35/37 check page stride and a rendered footer pixel, pause panel placement without nested offsets, stable repeated updates and restoration on leaving the tab. These are view-level tests; the newly patched APK still needs a physical-device playback/pause/scroll check, especially for Facebook's separate SurfaceView compositor.

## Messenger links

The installed device reports Facebook domains as approved and an ordinary ACTION_VIEW resolves to Facebook. Messenger nevertheless has its own `Start launchSystemBrowser` branch using Meta's browser launcher. The existing re-signing repair only addressed Threads and Instagram family launchers; it did not repair this Facebook-to-browser route.

Immediately before the native system-browser call, the re-signing repair now asks FamilyLinks.openFacebook whether Android selected a Facebook handler for this Facebook HTTP(S) URL. The helper uses a clean VIEW/BROWSABLE resolution, accepts the selected Facebook activity (including a renamed package), and starts that explicit activity with the unchanged URL. A successful launch skips the original browser call once; declines and failures preserve the original call and coroutine bookkeeping. It does not change Android link preferences or force Facebook when the user selected a browser. Unrelated hosts, embedded credentials and non-web actions are ignored. No URLs are logged.

The injected scratch register must be dead at the call and immediately overwritten by the native const on both branches. Unexpected bytecode shapes stop patching rather than risking register corruption. Runtime regressions cover posts/reels/short URLs, renamed packages, original intent immutability, one launch, browser selections, missing/refused apps and spoofed domains on API 35/37. CLI validation checks the actual stock 584.1 arm64 APK; other listed APK variants require separate validation if their call shape differs.
