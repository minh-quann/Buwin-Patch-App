import java.io.*;import java.util.*;import java.util.jar.*;
import app.morphe.patcher.patch.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.*;

/** Loads every patch and resolves every extension dependency, including unnamed initializers. */
public final class CheckBundle {
 public static void main(String[] args)throws Exception {
  try(var jar=new JarFile(args[0])) {
   var entry=jar.getJarEntry("buwin/canonical-inputs.json");
   if(entry==null)throw new IllegalStateException("Missing build inputs");
   String json=new String(jar.getInputStream(entry).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
   StringBuilder text=new StringBuilder("hushgram-production-inputs-v1\n");
   for(String key:List.of("source","catalog","toolchain")) {
    var pattern=java.util.regex.Pattern.compile("\""+key+"Sha256\"\\s*:\\s*\"([0-9a-f]{64})\"");
    var match=pattern.matcher(json);if(!match.find())throw new IllegalStateException("Missing input digest: "+key);
    text.append(key).append(':').append(match.group(1)).append('\n');
   }
   String id="hg1:"+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
   if(!id.equals(jar.getManifest().getMainAttributes().getValue("HushGram-Build-Identity")))throw new IllegalStateException("Build identity mismatch");
  }
  var loader=new PatchLoader.Jar(Set.of(new File(args[0])));
  var named=loader.stream().toList();var seen=Collections.newSetFromMap(new IdentityHashMap<Patch<?>,Boolean>());
  var queue=new ArrayDeque<Patch<?>>();queue.addAll(named);int extensions=0;
  Map<String,Integer> targets=new TreeMap<>();Map<String,Set<String>> names=new TreeMap<>();
  for(Patch<?> patch:named) {
   if(patch.getName()==null)continue;
   if(patch.getCompatibility()==null)throw new IllegalStateException("Named patch has no package boundary: "+patch.getName());
   for(var c:patch.getCompatibility()) {
    String pkg=c.getPackageName();if(pkg==null)throw new IllegalStateException("Unbounded patch: "+patch.getName());
    targets.merge(pkg,1,Integer::sum);
    if(!names.computeIfAbsent(pkg,k->new HashSet<>()).add(patch.getName()))throw new IllegalStateException("Ambiguous patch name for "+pkg+": "+patch.getName());
   }
  }
  while(!queue.isEmpty()) {
   var patch=queue.remove();if(!seen.add(patch))continue;queue.addAll(patch.getDependencies());
   if(patch instanceof BytecodePatch bytecode)for(var provider:bytecode.getExtensionStreamProviders$morphe_patcher())for(var stream:provider.get())try(var input=stream.get()) {
    if(input==null)throw new IllegalStateException("Missing extension for "+patch.getName());
    byte[] data=input.readAllBytes();var dex=new DexBackedDexFile(Opcodes.getDefault(),java.nio.ByteBuffer.wrap(data));
    if(dex.getClasses().isEmpty())throw new IllegalStateException("Empty extension");
    for(var type:dex.getClasses())if(type.getType().equals("Lapp/hushtelegram/extension/telegram/ads/ProxyPromotions;")) {
     boolean callable=false;
     for(var method:type.getMethods())if(method.getName().equals("isSponsoredProxyDialog"))
      callable=AccessFlags.PUBLIC.isSet(method.getAccessFlags())&&AccessFlags.STATIC.isSet(method.getAccessFlags())&&method.getImplementation()!=null;
     if(!callable)throw new IllegalStateException("Telegram proxy hook is not callable");
    }
    extensions++;
   }
  }
  if(!names.getOrDefault("com.facebook.orca",Set.of()).contains("Buwin Liquid Glass"))throw new IllegalStateException("Missing Messenger glass patch");
  System.out.println("Public patches: "+named.size());targets.forEach((pkg,count)->System.out.println(pkg+": "+count));
  System.out.println("Resolved extension streams: "+extensions);System.out.println("PASS: all patch classes loaded; package boundaries, unique names and extension resources verified");
 }
}
