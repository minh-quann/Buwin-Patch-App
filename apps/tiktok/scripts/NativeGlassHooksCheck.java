/* Validates real TikTok native anchors and DEX encoding without exporting an APK.
 * Run with the rebuilt MPP and Morphe Desktop JAR on the Java classpath, followed
 * by original APK, NativeBottomBarHooks.kt and an output directory as arguments.
 */
import app.morphe.patcher.*;
import app.morphe.patcher.patch.*;
import app.morphe.patcher.dex.*;
import app.morphe.patcher.util.*;
import app.morphe.patches.tiktok.interaction.videooverlays.NativeBottomBarHooksKt;
import com.android.tools.smali.dexlib2.dexbacked.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
public class NativeGlassHooksCheck {
    public static void main(String[] args) throws Exception {
        var dexes = new ArrayList<DexBackedDexFile>();
        try (var zip = new ZipFile(args[0])) {
            for (var e : Collections.list(zip.entries()))
                if (e.getName().matches("classes\\d*\\.dex"))
                    dexes.add(DexBackedDexFile.fromInputStream(
                        null, new BufferedInputStream(zip.getInputStream(e))));
        }
        var wanted = new HashSet<String>();
        var matcher = Pattern.compile("L[a-zA-Z0-9_/$]+;").matcher(Files.readString(Path.of(args[1])));
        while (matcher.find()) wanted.add(matcher.group());
        wanted.add("LX/05pn;");
        var classes = new LinkedHashMap<String, ClassDef>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var dex : dexes)
                for (var c : dex.getClasses())
                    if (wanted.contains(c.getType()) && !classes.containsKey(c.getType())) {
                        classes.put(c.getType(), c);
                        wanted.add(c.getSuperclass());
                        for (var m : c.getMethods()) wanted.add(m.getReturnType());
                        changed = true;
                    }
        }
        var cfg = new PatcherConfig(new File(args[0]), new File(args[2]), Set.of(), BytecodeMode.FULL,
            NoOpDexVerifier.INSTANCE, null, null, true);
        try (var ctx = new BytecodePatchContext(
                 cfg, new PackageMetadata("com.zhiliaoapp.musically", "47.4.3", "2024704030", null))) {
            ctx.setPatchClasses$morphe_patcher(new PatchClasses(new LinkedHashSet<>(classes.values())));
            ctx.setOpcodes$morphe_patcher(dexes.get(0).getOpcodes());
            NativeBottomBarHooksKt.resolveNativeBottomBar(ctx).invoke();
            var pool = new DexPool(dexes.get(0).getOpcodes());
            int hooks = 0;
            for (var c : classes.values()) {
                var patched = ctx.classDefBy(c.getType());
                pool.internClass(patched);
                for (var m : patched.getMethods())
                    if (m.getImplementation() != null)
                        for (var i : m.getImplementation().getInstructions())
                            if (i instanceof ReferenceInstruction r
                                && r.getReference() instanceof MethodReference ref
                                && ref.getDefiningClass().startsWith("Lapp/morphe/extension/tiktok/")
                                && (ref.getName().equals("clipCell") || ref.getName().equals("pinch")
                                    || ref.getName().equals("finishDetailInput")
                                    || ref.getName().equals("measureDetailPage")
                                    || ref.getName().equals("rememberAweme") || ref.getName().equals("bind")
                                    || ref.getName().equals("cover") || ref.getName().equals("rememberCover")
                                    || ref.getName().equals("detailHeightSpec")
                                    || ref.getName().equals("canScroll"))) {
                                hooks++;
                                System.out.println(c.getType() + "->" + m.getName() + " => " + ref);
                            }
            }
            if (hooks != 12)
                throw new IllegalStateException("Expected native geometry plus photo identity, background "
                                                + "binds/callback and DM measure spec, got "
                    + hooks);
            var mask = ctx.classDefBy("Lcom/ss/android/ugc/aweme/feed/ui/seekbar/VideoSeekBarMaskView;");
            var maskTouch = java.util.stream.StreamSupport.stream(mask.getMethods().spliterator(), false)
                                .filter(m -> m.getName().equals("dispatchTouchEvent"))
                                .findFirst()
                                .orElseThrow();
            var first = maskTouch.getImplementation().getInstructions().iterator().next();
            if (!(first instanceof ReferenceInstruction maskRef)
                || !maskRef.getReference().toString().contains("NativeGlassBar;->dispatchFromMask"))
                throw new IllegalStateException("Mask must claim capsule before native seek dispatch");
            var tabs = ctx.classDefBy("LX/05pn;");
            var tabTouch = java.util.stream.StreamSupport.stream(tabs.getMethods().spliterator(), false)
                               .filter(m -> m.getName().equals("dispatchTouchEvent"))
                               .findFirst()
                               .orElseThrow();
            first = tabTouch.getImplementation().getInstructions().iterator().next();
            if (!(first instanceof ReferenceInstruction tabRef)
                || !tabRef.getReference().toString().contains("NativeGlassBar;->consumeTouch"))
                throw new IllegalStateException("Compose must claim native bar touches before super");
            int scene = 0;
            for (var m : mask.getMethods())
                if (m.getName().equals("dispatchDraw") || m.getName().equals("drawChild")) {
                    int supers = 0;
                    for (var i : m.getImplementation().getInstructions())
                        if (i instanceof ReferenceInstruction r
                            && r.getReference() instanceof MethodReference ref) {
                            if (ref.getDefiningClass().equals("Landroid/widget/FrameLayout;")
                                && ref.getName().equals(m.getName()))
                                supers++;
                            if (ref.getDefiningClass().equals(
                                    "Lapp/morphe/extension/tiktok/glass/NativeGlassRenderer;"))
                                scene++;
                        }
                    if (supers != 1)
                        throw new IllegalStateException(
                            "Native drawing must be traversed exactly once: " + m.getName());
                }
            if (scene != 4)
                throw new IllegalStateException("Missing scene bridge hooks: " + scene);
            int textureGates = 0;
            for (String factory : List.of("LX/08NA;", "LX/0HjY;"))
                for (var m : ctx.classDefBy(factory).getMethods()) {
                    if (m.getImplementation() == null)
                        continue;
                    var code = new ArrayList<Instruction>();
                    m.getImplementation().getInstructions().forEach(code::add);
                    for (int i = 0; i < code.size(); i++)
                        if (code.get(i) instanceof ReferenceInstruction r
                            && r.getReference() instanceof MethodReference ref
                            && ref.getDefiningClass().equals(
                                "Lapp/morphe/extension/tiktok/feed/NativeGlassPlayer;")
                            && ref.getName().equals("preferTexture")) {
                            textureGates++;
                            if (code.get(i - 1).getOpcode() != com.android.tools.smali.dexlib2.Opcode.IF_EQZ
                                || code.get(i + 1).getOpcode()
                                    != com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT
                                || code.get(i + 2).getOpcode()
                                    != com.android.tools.smali.dexlib2.Opcode.XOR_INT_LIT8)
                                throw new IllegalStateException("Player gate must preserve native false and "
                                                                + "invert only the texture opt-in");
                        }
                }
            if (textureGates != 5)
                throw new IllegalStateException(
                    "Expected five gates across all three native factory entry points, got " + textureGates);
            System.out.println("Verified five scoped texture choices across three player factories");
            for (String type : List.of("LX/0KOM;", "LX/0KOK;")) {
                var method = java.util.stream.StreamSupport.stream(ctx.classDefBy(type).getMethods().spliterator(), false)
                    .filter(m -> m.getName().equals("onMeasure")).findFirst().orElseThrow();
                var code = new ArrayList<Instruction>(); method.getImplementation().getInstructions().forEach(code::add);
                if (!(code.get(3) instanceof ReferenceInstruction call)
                    || !call.getReference().toString().contains("NativeLivePreview;->measure"))
                    throw new IllegalStateException("LIVE renderer missing feed crop/classification hook: " + type);
                if (type.equals("LX/0KOK;")) {
                    int jump = -1;
                    for (int j = 0; j < code.size(); j++) {
                        if (code.get(j) instanceof ReferenceInstruction r
                            && r.getReference() instanceof MethodReference ref
                            && ref.getName().equals("setMeasuredDimension")) { jump = j+1; break; }
                    }
                    if (jump < 0 || code.get(jump).getOpcode() != com.android.tools.smali.dexlib2.Opcode.GOTO_16)
                        throw new IllegalStateException("Texture crop must preserve native post-measure callbacks");
                    int delta = ((OffsetInstruction)code.get(jump)).getCodeOffset(), offset = 0, target = jump;
                    while (offset < delta) offset += code.get(target++).getCodeUnits();
                    if (offset != delta || !(code.get(target) instanceof ReferenceInstruction r)
                        || !r.getReference().toString().contains("LX/0KOK;->LLJJIJIIJIL:"))
                        throw new IllegalStateException("Texture crop must rejoin original DataChannel/smooth-enter tail");
                }
                for (int index : List.of(1, 2)) {
                    var field = (FieldReference)((ReferenceInstruction)code.get(index)).getReference();
                    if (!field.getDefiningClass().equals(type))
                        throw new IllegalStateException("LIVE dimensions must come from its own renderer");
                }
            }
            var live = java.util.stream.StreamSupport.stream(ctx.classDefBy("LX/1MOf;").getMethods().spliterator(), false)
                .filter(m -> m.getName().equals("LIZJ")).findFirst().orElseThrow();
            var liveCode = new ArrayList<Instruction>(); live.getImplementation().getInstructions().forEach(liveCode::add);
            int optIns = 0;
            for (int i = 0; i < liveCode.size(); i++) {
                if (!(liveCode.get(i) instanceof ReferenceInstruction call)
                    || !call.getReference().toString().contains("NativeGlassPlayer;->preferLiveTexture")) continue;
                optIns++;
                if (liveCode.get(i+1).getOpcode() != com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT
                    || liveCode.get(i+2).getOpcode() != com.android.tools.smali.dexlib2.Opcode.IF_NEZ
                    || !((ReferenceInstruction)liveCode.get(i+3)).getReference().toString().equals("LX/0KOM;"))
                    throw new IllegalStateException("LIVE opt-in must guard only native SurfaceView allocation");
                int targetOffset = ((OffsetInstruction)liveCode.get(i+2)).getCodeOffset();
                int offset = 0, target = i+2;
                while (offset < targetOffset && target < liveCode.size()) offset += liveCode.get(target++).getCodeUnits();
                if (offset != targetOffset || liveCode.get(target).getOpcode() != com.android.tools.smali.dexlib2.Opcode.IF_NEZ
                    || ((OneRegisterInstruction)liveCode.get(target)).getRegisterA() != 3
                    || !((ReferenceInstruction)liveCode.get(target+1)).getReference().toString().equals("Landroid/content/MutableContextWrapper;"))
                    throw new IllegalStateException("LIVE must use original audio/video texture branch");
            }
            if (optIns != 1) throw new IllegalStateException("Expected one scoped LIVE backend opt-in");
            System.out.println("Verified LIVE native texture branch, cache-preserving insertion and both renderer measure hooks");
            int accentHooks = 0;
            for (var original : classes.values()) {
                for (var method : ctx.classDefBy(original.getType()).getMethods()) {
                    if (method.getImplementation() == null) continue;
                    var code = new ArrayList<Instruction>();
                    method.getImplementation().getInstructions().forEach(code::add);
                    for (int i = 0; i < code.size(); i++) {
                        if (!(code.get(i) instanceof ReferenceInstruction call)
                            || !(call.getReference() instanceof MethodReference ref)
                            || !ref.getDefiningClass().equals("Lapp/morphe/extension/tiktok/theme/RuntimeAccent;")) continue;
                        int previous = i - 1;
                        if (code.get(previous).getOpcode() == com.android.tools.smali.dexlib2.Opcode.MOVE_RESULT) previous--;
                        if (!(code.get(previous) instanceof ReferenceInstruction nativeCall)
                            || !(nativeCall.getReference() instanceof MethodReference nativeRef)
                            || !nativeRef.getName().equals("resolveAttribute"))
                            throw new IllegalStateException("Accent bridge separated from native resolveAttribute");
                        var nativeArgs = (FiveRegisterInstruction) code.get(previous);
                        var bridgeArgs = (FiveRegisterInstruction) code.get(i);
                        if (nativeArgs.getRegisterC() != bridgeArgs.getRegisterC()
                            || nativeArgs.getRegisterD() != bridgeArgs.getRegisterD()
                            || nativeArgs.getRegisterE() != bridgeArgs.getRegisterE()
                            || bridgeArgs.getRegisterCount() != 3)
                            throw new IllegalStateException("Accent bridge forwards the wrong TypedValue/attribute/theme");
                        accentHooks++;
                    }
                }
            }
            if (accentHooks != 6) throw new IllegalStateException("Expected six reviewed TUX accent hooks, got " + accentHooks);
            System.out.println("Verified six runtime accent hooks and native argument/move-result preservation");
            var out = Path.of(args[2], "checked-native-hooks.dex");
            Files.createDirectories(out.getParent());
            var data = new com.android.tools.smali.dexlib2.writer.io.FileDataStore(out.toFile());
            try {
                pool.writeTo(data);
            } finally {
                data.close();
            }
            System.out.println("Native hook anchors, insertion and DEX encoding verified: " + out);
        }
    }
}
