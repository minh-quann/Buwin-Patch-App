"""Guard the author's component against accidental replacement by native approximations."""
import hashlib,json,unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class OriginalKyantSourceTest(unittest.TestCase):
 def test_mebieco_rendering_and_legacy_helpers_preserve_author_sources(self):
  manifest=json.loads((ROOT/'third-party/kyant0-backdrop/mebieco.sha256.json').read_text())
  for name,expected in manifest.items():
   if name == 'components/LiquidBottomTabs.kt':
    # Input ownership intentionally uses the shared hold-anywhere core now.
    # Rendering is independently locked below; vendored helpers stay pinned.
    continue
   with self.subTest(source=name):
    text=(ROOT/'extensions/tiktok/src/glass/kotlin/app/morphe/extension/tiktok/glass/mebieco'/name).read_text()
    text=text.split('\n',1)[1].replace('app.morphe.extension.tiktok.glass.mebieco','expo.modules.liquidglassnative')
    # The approved adapter parameter changes blur strength only; compare all other
    # effects/gestures against the original MEBIECO source bytes.
    text=text.replace('    blurRadiusDp: Float = 4f,\n','').replace('blur(blurRadiusDp.dp.toPx())','blur(4f.dp.toPx())')
    # The native adapter tints glyphs individually so the create button can invert
    # its neutral ink. Default rendering/effects/gestures remain the author's.
    text=text.replace('    tintActiveContent: Boolean = true,\n','').replace('if (tintActiveContent) ColorFilter.tint(accentColor) else null','ColorFilter.tint(accentColor)')
    self.assertEqual(expected,hashlib.sha256(text.encode()).hexdigest())
 def test_original_component_effect_and_gesture_bodies_are_unchanged(self):
  manifest=json.loads((ROOT/'third-party/kyant0-backdrop/sources.sha256.json').read_text())
  for name,expected in manifest.items():
   with self.subTest(source=name):
    text=(ROOT/'extensions/tiktok/src/glass/kotlin/app/morphe/extension/tiktok/glass/upstream'/name).read_text()
    self.assertTrue(text.startswith('/* Kyant0 AndroidLiquidGlass'))
    text=text.split('\n',1)[1].replace('app.morphe.extension.tiktok.glass.upstream','com.kyant.backdrop.catalog')
    self.assertEqual(expected,hashlib.sha256(text.encode()).hexdigest())
 def test_active_adapter_uses_shared_physics_and_glow_without_changing_rendering(self):
  text=(ROOT/'extensions/tiktok/src/glass/kotlin/app/morphe/extension/tiktok/glass/mebieco/components/LiquidBottomTabs.kt').read_text()
  self.assertIn('import app.buwin.glass.DampedDragAnimation',text)
  self.assertIn('import app.buwin.glass.InteractiveHighlight',text)
  self.assertNotIn('updateValue(initialTabValue)',text)
  render=text[text.index('        // 1. Tab bar background layer'):text.index('        // Touch overlay: captures touch anywhere on the tab bar,')]
  expected=json.loads((ROOT/'third-party/kyant0-backdrop/adapter-rendering.sha256.json').read_text())['LiquidBottomTabs.render']
  self.assertEqual(expected,hashlib.sha256(render.encode()).hexdigest())
  self.assertIn('pressedScale = 67f / 48f',text)
if __name__=='__main__':unittest.main()
