package t; import android.app.*; import android.content.*; import android.content.pm.*; import android.os.*; import android.view.*; import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*; import org.robolectric.shadow.api.Shadow; import org.robolectric.shadows.*; import java.io.*; import java.util.*;
import static org.junit.Assert.*;
/** An NWD unit: no Topway class, but the unit maker's Bluetooth service. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=34,qualifiers="w1024dp-h600dp-land-mdpi")
public class NwdTest extends SimTest {
  com.bt.BTFeature.Fake bt=new com.bt.BTFeature.Fake(); Application app; Activity a;
  @Override public void sim() {}
  void clear(String c,String f) throws Exception { java.lang.reflect.Field x=Class.forName("app.btplus.car."+c).getDeclaredField(f); x.setAccessible(true); x.set(null,null); }
  void unit(boolean system) throws Exception { clear("BtLink","instance"); clear("UsbLog","context"); app=RuntimeEnvironment.getApplication(); ShadowPackageManager pm=Shadow.extract(app.getPackageManager());
    for(String n:new String[]{"com.bt.bc03","com.nwd.android.phone","com.shop.game"}){ PackageInfo p=new PackageInfo(); p.packageName=n; p.versionName="2.2.1"; p.applicationInfo=new ApplicationInfo(); p.applicationInfo.packageName=n; p.applicationInfo.enabled=true; if(system&&!n.contains("game")) p.applicationInfo.flags=ApplicationInfo.FLAG_SYSTEM;
      File d=new File(app.getCacheDir(),n); d.mkdirs(); File f=new File(d,"base.apk"); try(FileOutputStream o=new FileOutputStream(f)){ o.write(n.getBytes()); } p.applicationInfo.sourceDir=p.applicationInfo.publicSourceDir=f.getPath(); pm.installPackage(p); }
    ComponentName s=new ComponentName("com.bt.bc03","com.bt.bc03.BTService"); pm.addServiceIfNotPresent(s); pm.addIntentFilterForService(s,new IntentFilter("com.bt.ACTION_START_SERVICE"));
    ((ShadowApplication)Shadow.extract(app)).setComponentNameAndServiceForBindService(s,bt);
    java.lang.reflect.Method m=Class.forName("app.btplus.car.NwdChannel").getDeclaredMethod("look",Context.class); m.setAccessible(true); m.invoke(null,app); java.lang.reflect.Field k=Class.forName("app.btplus.car.NwdChannel").getDeclaredField("code"); k.setAccessible(true); k.set(null,getClass().getClassLoader());
    java.lang.reflect.Field g=Class.forName("app.btplus.car.WelcomeScreen").getDeclaredField("greeted"); g.setAccessible(true); g.set(null,true); }
  void launch() throws Exception { a=Robolectric.buildActivity((Class<? extends Activity>)Class.forName("app.btplus.car.MainActivity")).setup().get(); go(); }
  void go() throws Exception { idle(); idle(); }
  void news(String action,String... extra) throws Exception { Intent i=new Intent("com.bt.ACTION_"+action); for(int n=0;n<extra.length;n+=2) i.putExtra(extra[n],extra[n+1]); app.sendBroadcast(i); go(); }
  boolean has(String s){ return text(a.findViewById(android.R.id.content)).contains(s); }
  String text(View v){ if(v.getVisibility()!=0) return ""; StringBuilder b=new StringBuilder(v instanceof android.widget.TextView?((android.widget.TextView)v).getText()+"\n":""); if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++) b.append(text(((ViewGroup)v).getChildAt(i))); return b.toString(); }
  void press(String s) throws Exception { tap(a,s); go(); }
  void shot(String n) throws Exception { View v=a.findViewById(android.R.id.content); v.measure(View.MeasureSpec.makeMeasureSpec(1024,1<<30),View.MeasureSpec.makeMeasureSpec(576,1<<30)); v.layout(0,0,1024,576); android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(1024,576,android.graphics.Bitmap.Config.ARGB_8888); v.draw(new android.graphics.Canvas(b)); try(FileOutputStream o=new FileOutputStream("out/"+n+".png")){ b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,o); } }
  @Test public void nwd() throws Exception { unit(true); launch(); press("Music"); assertTrue(text(a.findViewById(android.R.id.content)),has("No phone connected")); assertFalse(has("Start demo")); shot("300-nwd-nophone");
    bt.linked=true; news("HFP_ESTABLISHED"); news("A2DP_ESTABLISHED"); assertTrue(has("My iPhone")); assertTrue(bt.got.toString(),bt.got.containsAll(Arrays.asList("listen","song?","contacts","log")));
    news("AVRCP_MUSIC_ID3","extra_avrcp_id3_title","Tamally Maak","extra_avrcp_id3_artist","Amr Diab"); bt.plays=true; news("BT_MUSIC_PLAY"); bt.tell(9,267,83); go(); assertTrue(has("Tamally Maak")); assertTrue(has("Amr Diab")); assertTrue(text(a.findViewById(android.R.id.content)),has("4:27")); shot("301-nwd-song");
    bt.tell(9,84,267); go(); assertTrue("either order",has("4:27"));
    press("Pause"); idle(); idle(); assertTrue(bt.got.toString(),bt.got.contains("play 0")); assertTrue(bt.got.contains("mute false")); press("Next song"); assertTrue(bt.got.contains("play 2")); press("Previous song"); assertTrue(bt.got.contains("play 3"));
    press("Calls"); assertTrue(has("Mum")); assertTrue(has("Work")); assertTrue(has("Missed")); press("Contacts"); assertTrue(has("محمد")); shot("302-nwd-contacts");
    press("Key 1"); press("Key 7"); press("Call this number"); assertTrue(bt.got.toString(),bt.got.contains("dial 17")); bt.call=2; news("BT_OUTGOING_CALL","extra_phone_number","17"); bt.call=3; news("BT_BEGIN_CALL_ONLINE"); shot("303-nwd-call"); int n=bt.got.size(); press("Hang up"); assertTrue(bt.got.toString(),bt.got.subList(n,bt.got.size()).contains("cancel")); bt.call=0; news("BT_END_CALL");
    bt.call=1; news("BT_INCOMING_CALL"); news("BT_INCOMING_NUMBER","extra_phone_number","+97333334444"); news("BT_INCOMING_NAME","extra_phone_name","Mum"); shot("304-nwd-incoming"); assertTrue(has("Mum")); press("Answer"); assertTrue(bt.got.contains("answer")); bt.call=3; news("BT_BEGIN_CALL_ONLINE"); bt.call=0; news("BT_END_CALL");
    bt.linked=false; news("HFP_RELEASE"); press("Music"); assertTrue(has("No phone connected")); assertFalse(bt.got.contains("RESET")||bt.got.contains("DELETE")); }
  @Test public void report() throws Exception { unit(true); launch(); File usb=ShadowEnvironment.addExternalDir("usb0"); File[] all=a.getExternalFilesDirs(null); File mine=all[all.length-1]; ShadowEnvironment.setExternalStorageRemovable(mine,true); ShadowEnvironment.setExternalStorageState(mine,Environment.MEDIA_MOUNTED);
    press("Setup"); press("Bluetooth"); shot("305-nwd-setup"); press("Save to USB"); for(int i=0;i<40&&!has("Saved. Apps copied: 2");i++){ Thread.sleep(50); go(); } assertTrue(text(a.findViewById(android.R.id.content)),has("Saved. Apps copied: 2"));
    File d=new File(mine,"unit-report"); assertEquals("[com.bt.bc03.apk, com.nwd.android.phone.apk, report.txt]",Arrays.toString(sorted(d.list()))); String r=new String(java.nio.file.Files.readAllBytes(new File(d,"report.txt").toPath()),"UTF-8"); System.out.println(r); assertTrue(r.contains("13  boolean dial_BC(String )")); assertFalse(r.contains("game")); assertFalse(r.toLowerCase().contains("serial")); }
  static String[] sorted(String[] s){ Arrays.sort(s); return s; }
  @Test public void notTheUnits() throws Exception { unit(false); launch(); press("Music"); assertTrue("a service of an app that didn't come with the unit is left alone",has("Start demo")); assertTrue(bt.got.isEmpty()); shot("306-unknown"); press("Calls"); assertTrue(has("save a unit report")); shot("307-unknown-calls"); }
}
