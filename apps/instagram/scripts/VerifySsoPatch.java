import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod;
public class VerifySsoPatch {
 static java.lang.reflect.Method patch;
 static MutableMethod fixture(int registers, boolean includeProvider, boolean isStatic) {
  var params=List.of(new ImmutableMethodParameter("Landroid/content/Context;",null,null),
    new ImmutableMethodParameter("Lfixture/Resolver;",null,null),new ImmutableMethodParameter("Ljava/lang/String;",null,null));
  List<ImmutableInstruction> ins=new ArrayList<>();
  if(includeProvider){ins.add(new ImmutableInstruction21t(Opcode.IF_EQZ,0,2));ins.add(new ImmutableInstruction21c(Opcode.CONST_STRING,10,new ImmutableStringReference("UserValuesProvider")));}
  ins.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,10));
  return new MutableMethod(new ImmutableMethod("Lfixture/Sso;","resolve",params,"Lcom/facebook/fblibraries/fblogin/FirstPartySsoSessionInfo;",isStatic?AccessFlags.STATIC.getValue():0,Set.of(),Set.of(),new ImmutableMethodImplementation(registers,ins,null,null)));
 }
 static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
 static void refused(MutableMethod m)throws Exception{try{patch.invoke(null,m);throw new AssertionError("accepted changed native shape");}catch(java.lang.reflect.InvocationTargetException expected){check(expected.getCause().getClass().getSimpleName().equals("PatchException"),expected.toString());}}
 public static void main(String[] args)throws Exception{
  patch=Class.forName("app.buwin.bundle.instagram.patches.instagram.misc.resignedtrust.FacebookSsoKt").getDeclaredMethod("routeFacebookSsoProvider",MutableMethod.class);
  for(int registers:new int[]{30,300}){
   var m=fixture(registers,true,true);patch.invoke(null,m);var ins=m.getImplementation().getInstructions();
   check(ins.get(1).getOpcode()==Opcode.INVOKE_STATIC_RANGE,"missing range call");
   var range=(RegisterRangeInstruction)ins.get(1);check(range.getStartRegister()==registers-3&&range.getRegisterCount()==3,"high parameter registers truncated");
   check(ins.get(2).getOpcode()==Opcode.MOVE_RESULT_OBJECT&&((OneRegisterInstruction)ins.get(2)).getRegisterA()==10,"result destination changed");
   check(ins.get(3).getOpcode()==Opcode.RETURN_OBJECT,"native continuation changed");
   check(((OffsetInstruction)ins.get(0)).getCodeOffset()==2,"native branch label changed");
  }
  refused(fixture(30,false,true));refused(fixture(30,true,false));
  patch=Class.forName("app.buwin.bundle.instagram.patches.instagram.misc.resignedtrust.FacebookSsoKt").getDeclaredMethod("prepareFacebookStartupSso",MutableMethod.class);
  for(int registers:new int[]{30,300}){
   var params=List.of(new ImmutableMethodParameter("Landroid/content/Context;",null,null),new ImmutableMethodParameter("Lfixture/Session;",null,null));
   var m=new MutableMethod(new ImmutableMethod("Lfixture/Startup;","resolve",params,"Lfixture/Account;",AccessFlags.STATIC.getValue(),Set.of(),Set.of(),new ImmutableMethodImplementation(registers,List.of(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)),null,null)));
   patch.invoke(null,m);
   var ins=m.getImplementation().getInstructions();
   check(ins.get(0).getOpcode()==Opcode.INVOKE_STATIC_RANGE,"missing startup range call");
   var range=(RegisterRangeInstruction)ins.get(0);
   check(range.getStartRegister()==registers-2&&range.getRegisterCount()==1,"startup context register truncated");
   check(ins.get(1).getOpcode()==Opcode.RETURN_OBJECT,"startup native body changed");
  }
  refused(fixture(30,true,true));
  System.out.println("PASS: SSO patch preserves branch labels, result register and high p0..p2 registers; changed shapes refused");
 }
}
