package t;
import android.app.Activity; import android.graphics.*; import android.os.*; import android.tw.john.TWUtil; import android.view.*; import android.widget.*;
import org.junit.*; import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*; import org.robolectric.android.controller.ActivityController;
import android.content.*; import java.io.*; import java.time.Duration; import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=34,qualifiers="w1024dp-h600dp-land-mdpi")
public class UiTest {
  static String Q="";
  ActivityController<? extends Activity> c; Activity a;
  @Before public void up() throws Exception { TWUtil.sent.clear(); TWUtil.fail=false; TWUtil.h=null;
    java.lang.reflect.Field f=Class.forName("app.btplus.car.BtLink").getDeclaredField("instance"); f.setAccessible(true); f.set(null,null); f=Class.forName("app.btplus.car.UsbLog").getDeclaredField("context"); f.setAccessible(true); f.set(null,null); TWUtil.path=0; for(String fn:new String[]{"available","checkedThisRun"}){ java.lang.reflect.Field z=Class.forName("app.btplus.car.MainActivity").getDeclaredField(fn); z.setAccessible(true); z.set(null, fn.equals("available")?null:(Object)false); } }
  void launch() throws Exception { c=Robolectric.buildActivity((Class<? extends Activity>)Class.forName("app.btplus.car.MainActivity")).setup(); a=c.get(); settle(); }
  void settle() throws Exception { for(int i=0;i<12;i++){ Thread.sleep(15); for(Looper l:org.robolectric.shadows.ShadowLooper.getAllLoopers()) if(l!=Looper.getMainLooper()&&l.getThread().isAlive()) try{ org.robolectric.shadows.ShadowLooper.shadowMainLooper().getClass().cast(org.robolectric.shadow.api.Shadow.extract(l)).idleFor(Duration.ofMillis(100)); }catch(IllegalStateException dead){} org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle(); } }
  void shot(String n) throws Exception { View v=a.findViewById(android.R.id.content); int W=a.getResources().getDisplayMetrics().widthPixels,H=a.getResources().getDisplayMetrics().heightPixels-24;
    v.measure(View.MeasureSpec.makeMeasureSpec(W,1<<30),View.MeasureSpec.makeMeasureSpec(H,1<<30)); v.layout(0,0,W,H);
    Bitmap b=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888); Canvas k=new Canvas(b); k.drawColor(0xFF0E1217); v.draw(k);
    try(FileOutputStream o=new FileOutputStream("out/"+n+Q+".png")){ b.compress(Bitmap.CompressFormat.PNG,100,o);} }
  View find(View v,String s){ if(v.getVisibility()!=0) return null; if(v instanceof TextView&&((TextView)v).getText().toString().equals(s)) return v; if(s.contentEquals(v.getContentDescription()==null?"":v.getContentDescription())) return v;
    if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++){ View r=find(((ViewGroup)v).getChildAt(i),s); if(r!=null) return r;} return null; }
  void tap(String s) throws Exception { View v=find(a.findViewById(android.R.id.content),s); assertNotNull("no view "+s,v); assertTrue(v.isEnabled()); v.performClick(); settle(); }
  void r(int w,int x,int y,Object p,Object q) throws Exception { TWUtil.reply(w,x,y,p,q); settle(); }
  void phone() throws Exception { r(4,1,0,"A1B2C3D4E5F6","My iPhone"); r(4,2,0,"112233445566","Family phone"); r(31,0,0,"CAR-KIT",null); r(9,3,0,null,null); r(33,0,0,"0000",null); r(4,0,0,"A1B2C3D4E5F6","My iPhone"); }
  void run() throws Exception {
    original(true); launch(); assertTrue(TWUtil.sent.contains("ch8")); assertEquals(Arrays.asList("ch8","63488","8","3,3","10,255","30","32"),TWUtil.sent); shot("1-nophone");
    phone(); shot("2-ready");
    r(55,0,0,"Tamally Maak".getBytes("UTF-8"),"Amr Diab-#Tamally Maak".getBytes("UTF-8")); r(21,1,0,null,null); r(71,83000,267000,null,null); shot("3-playing");
    TWUtil.sent.clear(); r(769,8,0,null,null); assertEquals(Arrays.asList(),TWUtil.sent);
    tap("Next song"); assertEquals(Arrays.asList("20,2"),TWUtil.sent);
    TWUtil.sent.clear(); tap("Pause"); assertEquals(Arrays.asList("20,0"),TWUtil.sent);
    TWUtil.sent.clear(); tap("Previous song"); assertEquals(Arrays.asList("20,3"),TWUtil.sent);
    TWUtil.sent.clear(); r(769,0,0,null,null); assertEquals(Arrays.asList(),TWUtil.sent); tap("Pause"); assertEquals(Arrays.asList("40448,8","40465,192,8"),TWUtil.sent); tap("Pause"); assertEquals("20,0",TWUtil.sent.get(2));
    r(55,0,0,"أنا عايش ومش عايش وحكاية طويلة جدا لا تنتهي أبدا في هذا العنوان","عمرو دياب-#ألبوم"); shot("4-arabic");
    r(71,-5,0,null,null); r(55,0,0,null,null); r(55,0,0,"Song","No album here");
    tap("Phones"); shot("5-phones"); TWUtil.sent.clear(); tap("Search for phones"); assertEquals("28,255",TWUtil.sent.get(0));
    r(29,1,0,"AABBCCDDEEFF","Guest phone with a very long name that goes on"); r(29,2,0,"0102030405AA",null); r(29,3,0,"112233445566","Family phone"); shot("6-found");
    TWUtil.sent.clear(); tap("Pair"); assertEquals(Arrays.asList("28,0","28,1"),TWUtil.sent); shot("7-connecting");
    org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(21)); shot("8-failed");
    TWUtil.sent.clear(); tap("Disconnect"); assertEquals(Arrays.asList("6,0","38,0,0"),TWUtil.sent); r(7,0,0,null,null);
    TWUtil.sent.clear(); tap("Connect"); assertEquals("6,1,0,A1B2C3D4E5F6",TWUtil.sent.get(0));
    r(7,2,0,null,null); tap("Setup"); shot("9-setup"); tap("Amber"); shot("10-amber"); tap("Music"); shot("11-amber-music");
    c.pause().stop().start().resume(); settle(); c.recreate(); settle();
  }
  @Test @Config(sdk=27) @GraphicsMode(GraphicsMode.Mode.LEGACY) public void android81() throws Exception { Q="-legacy"; try{run();}finally{Q="";} }
  @Test public void normal() throws Exception { run(); }
  @Test @Config(sdk=34,qualifiers="w853dp-h480dp-land-hdpi") public void big() throws Exception { Q="-1280"; try{run();}finally{Q="";} }
  @Test @Config(sdk=34,qualifiers="w800dp-h480dp-land-mdpi") public void small() throws Exception { Q="-800"; try{run();}finally{Q="";} }
  @Test public void unreachable() throws Exception { TWUtil.fail=true; launch(); shot("12-unreachable"); tap("Setup"); shot("13-unreachable-setup"); tap("Open original app"); TWUtil.fail=false; tap("Check again"); tap("Phones"); }
  void original(boolean on) throws Exception { android.content.pm.PackageInfo p=new android.content.pm.PackageInfo(); p.packageName="com.tw.bt"; p.applicationInfo=new android.content.pm.ApplicationInfo(); p.applicationInfo.packageName="com.tw.bt"; p.applicationInfo.enabled=on;
    ((org.robolectric.shadows.ShadowPackageManager)org.robolectric.shadow.api.Shadow.extract(org.robolectric.RuntimeEnvironment.getApplication().getPackageManager())).installPackage(p); }
  File stick() throws Exception { File usb=org.robolectric.shadows.ShadowEnvironment.addExternalDir("usb0"); File[] all=a.getExternalFilesDirs(null); File mine=all[all.length-1]; org.robolectric.shadows.ShadowEnvironment.setExternalStorageRemovable(mine,true); org.robolectric.shadows.ShadowEnvironment.setExternalStorageState(mine,"mounted"); return mine; }
  boolean has(String s){ return dump(a.findViewById(android.R.id.content)).contains(s); }
  @Test public void calls() throws Exception { original(true); launch(); phone(); assertTrue(TWUtil.sent.toString(),TWUtil.sent.containsAll(Arrays.asList("22,255","22,127","26,255"))); r(769,8,0,null,null);
    for(int i=0;i<40;i++) TWUtil.reply(24,i,0,"+9733000"+(1000+i),i==3?"محمد":"Person "+(char)('A'+(39-i)%26)+i); TWUtil.reply(24,1<<24,0,"+97311112222","Sim friend"); r(24,40,0,"+97355556666",null);
    r(27,(3<<24),0,"+97333334444","Mum"); r(27,(1<<24)|1,0,"+97399998888",null); r(27,2,0,"+97311112222","Work");
    tap("Calls"); shot("20-recent"); assertTrue(has("Missed")); assertTrue(has("Received"));
    TWUtil.sent.clear(); tap("Key 1"); tap("Key 7"); tap("Key #"); tap("Delete"); tap("Call this number"); assertEquals(Arrays.asList("10,3,0,17"),TWUtil.sent);
    tap("Contacts"); shot("21-contacts"); TWUtil.sent.clear(); tap("Copy from phone"); assertEquals(Arrays.asList("22,1"),TWUtil.sent); r(23,1,0,null,null); assertTrue(has("Copying")); r(23,0,0,null,null); assertTrue(has("Copy from phone"));
    EditText e=(EditText)edit(a.findViewById(android.R.id.content)); e.setText("محم"); settle(); shot("22-search"); TWUtil.sent.clear(); tap("Call محمد"); assertEquals(Arrays.asList("10,3,0,+97330001003"),TWUtil.sent);
    tap("Music"); TWUtil.sent.clear(); r(11,1,0,"+97333334444","Mum"); shot("23-incoming"); assertTrue(has("Incoming call")); tap("Answer"); assertEquals(Arrays.asList("10,1"),TWUtil.sent);
    r(11,2,0,"+97333334444","Mum"); shot("24-active"); TWUtil.sent.clear(); tap("Key 5"); tap("Mute"); tap("Car / phone sound"); assertEquals(Arrays.asList("10,4,53","25","12"),TWUtil.sent);
    r(59,3,0,"+97312341234","Garage"); shot("25-second"); TWUtil.sent.clear(); tap("Decline the second call"); tap("Switch to the second call"); assertEquals(Arrays.asList("58,0","58,1"),TWUtil.sent);
    tap("Phones"); r(71,1000,2000,null,null); assertTrue(has("Your phones")); tap("Calls"); TWUtil.sent.clear(); tap("Hang up"); assertEquals(Arrays.asList("10,0"),TWUtil.sent); r(11,0,0,null,null); assertTrue(has("Enter a number"));
    tap("Music"); r(11,1,0,null,null); assertTrue(has("Unknown caller")); TWUtil.sent.clear(); tap("Decline"); assertEquals(Arrays.asList("10,2"),TWUtil.sent); r(11,0,0,null,null); assertNotNull(find(a.findViewById(android.R.id.content),"Next song"));
    assertFalse(TWUtil.sent.toString().contains("1283")); }
  View edit(View v){ if(v instanceof EditText) return v; if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++){ View r=edit(((ViewGroup)v).getChildAt(i)); if(r!=null) return r;} return null; }
  @Test public void names() throws Exception { original(true); launch(); phone(); tap("Setup"); assertTrue(has("Name: CAR-KIT")); assertTrue(has("PIN: 0000")); shot("26-setup"); TWUtil.sent.clear(); tap("Change name");
    android.app.AlertDialog d=(android.app.AlertDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog(); ((EditText)edit(d.getWindow().getDecorView())).setText("My Car"); d.getButton(-1).performClick(); settle(); assertEquals(Arrays.asList("30,0,0,My Car","30"),TWUtil.sent);
    TWUtil.sent.clear(); tap("Change PIN"); d=(android.app.AlertDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog(); ((EditText)edit(d.getWindow().getDecorView())).setText("12"); d.getButton(-1).performClick(); settle(); assertTrue(TWUtil.sent.isEmpty());
    r(31,0,0,"",null); r(33,0,0,null,null); shot("27-lost"); tap("Put the name and PIN back"); assertEquals(Arrays.asList("30,0,0,CAR-KIT","30","32,0,0,0000","32"),TWUtil.sent); }
  @Test public void log() throws Exception { original(true); launch(); phone(); File f=new File(stick(),"bluetooth-plus-log.txt"); TWUtil.path=1; r(24,0,0,"+97333334444","Mum"); r(11,2,0,"+97333334444","Mum"); tap("Key 5"); r(55,0,0,"Secret song","X"); tap("Setup"); for(int i=0;i<25;i++) settle();
    String l=new String(java.nio.file.Files.readAllBytes(f.toPath()),"UTF-8"); System.out.println(l); for(String no:new String[]{"97333334444","Mum","CAR-KIT","My iPhone","A1B2C3D4E5F6","Secret","t4 0000","10,4,53"}) assertFalse(no,l.contains(no)); assertTrue(l.contains("sent 8")&&l.contains("got  11(2,0) t12 t3")&&l.contains("sent 10,4,key")); assertTrue(has("saving to the USB stick")); }
  @Test public void alone() throws Exception { original(false); launch(); Intent s=org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedService(); assertNotNull(s);
    org.robolectric.android.controller.ServiceController<? extends android.app.Service> sc=Robolectric.buildService((Class<? extends android.app.Service>)Class.forName("app.btplus.car.CallService"),s).create().startCommand(0,1); settle(); phone();
    TWUtil.sent.clear(); r(769,8,0,null,null); assertEquals(Arrays.asList("20,0","46,1"),TWUtil.sent); TWUtil.sent.clear(); r(55,0,0,"Song","Me-#Al"); assertEquals(Arrays.asList("40704,8,0,Song","1296,19,b8","1296,3,b12","1296,35,b8"),TWUtil.sent);
    TWUtil.sent.clear(); r(40456,3,0,null,null); r(40456,0,3,"+97312",null); assertEquals(Arrays.asList("20,2","10,3,0,+97312"),TWUtil.sent);
    c.pause().stop(); TWUtil.sent.clear(); r(13,2,0,null,null); r(47,1,0,null,null); r(11,1,0,"+97333334444","Mum"); assertEquals(Arrays.asList("770,2","770,2","1283,1"),TWUtil.sent);
    android.app.Application app=org.robolectric.RuntimeEnvironment.getApplication(); org.robolectric.shadows.ShadowWindowManagerImpl w=org.robolectric.shadow.api.Shadow.extract(sc.get().getSystemService("window")); int base=w.getViews().size()-1; assertEquals(base+1,w.getViews().size()); View card=w.getViews().get(base); snap(card,"28-window"); TWUtil.sent.clear(); find(card,"Answer").performClick(); settle(); r(513,1,24,null,null); assertEquals(Arrays.asList("10,1","10,1"),TWUtil.sent);
    r(11,2,0,null,null); assertEquals(base+1,w.getViews().size()); card=w.getViews().get(base); snap(card,"29-window"); assertNull(find(card,"Answer")); assertEquals("1283,3",TWUtil.sent.get(2)); find(card,"Hang up").performClick(); settle(); r(11,0,0,null,null); assertEquals(base,w.getViews().size());
    r(11,1,0,null,null); assertEquals(base+1,w.getViews().size()); c.start().resume(); settle(); assertEquals(base,w.getViews().size()); assertTrue(has("Unknown caller")); r(11,0,0,null,null); r(769,0,0,null,null); assertTrue(TWUtil.sent.contains("20,1")&&TWUtil.sent.contains("46,0")); tap("Setup"); shot("30-alone-setup"); assertTrue(has("off, Bluetooth+ does its work")); sc.destroy(); }
  /** Stand-in for the unit's debugging service: checks the sign-in the way Android does. */
  static class Unit extends Thread { final java.net.ServerSocket ss; final boolean allow; volatile String command, key; volatile boolean signed; volatile int asks; Throwable bad; Runnable effect;
    Unit(boolean allow) throws Exception { this.allow=allow; ss=new java.net.ServerSocket(5555,5,java.net.InetAddress.getByName("127.0.0.1")); setDaemon(true); start(); }
    java.nio.ByteBuffer rd(DataInputStream in,int[] d) throws Exception { byte[] h=new byte[24]; in.readFully(h); java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(h).order(java.nio.ByteOrder.LITTLE_ENDIAN); if(b.getInt(20)!=~b.getInt(0)) throw new Exception("magic"); byte[] x=new byte[b.getInt(12)]; in.readFully(x); int sum=0; for(byte y:x) sum+=y&255; if(sum!=b.getInt(16)) throw new Exception("sum"); d[0]=b.getInt(0); d[1]=b.getInt(4); return java.nio.ByteBuffer.wrap(x); }
    void wr(OutputStream o,String c,int a,int b,byte[] x) throws Exception { int k=c.charAt(0)|c.charAt(1)<<8|c.charAt(2)<<16|c.charAt(3)<<24; java.nio.ByteBuffer p=java.nio.ByteBuffer.allocate(24+x.length).order(java.nio.ByteOrder.LITTLE_ENDIAN); int sum=0; for(byte y:x) sum+=y&255; p.putInt(k).putInt(a).putInt(b).putInt(x.length).putInt(sum).putInt(~k).put(x); o.write(p.array()); }
    public void run(){ while(true) try(java.net.Socket s=ss.accept()){ DataInputStream in=new DataInputStream(s.getInputStream()); OutputStream o=s.getOutputStream(); int[] d=new int[2]; rd(in,d); byte[] tok=new byte[20]; new Random(5).nextBytes(tok); wr(o,"AUTH",1,0,tok); byte[] sig=rd(in,d).array();
        if(key==null){ wr(o,"AUTH",1,0,tok); String k=new String(rd(in,d).array(),"UTF-8"); if(d[1]!=3) throw new Exception("no key"); asks++; if(!allow){ continue; } key=k; }
        java.nio.ByteBuffer kb=java.nio.ByteBuffer.wrap(Base64.getDecoder().decode(key.split(" ")[0])).order(java.nio.ByteOrder.LITTLE_ENDIAN); byte[] n=new byte[256]; kb.position(8); kb.get(n); for(int i=0;i<128;i++){ byte t=n[i]; n[i]=n[255-i]; n[255-i]=t; } java.security.PublicKey pk=java.security.KeyFactory.getInstance("RSA").generatePublic(new java.security.spec.RSAPublicKeySpec(new java.math.BigInteger(1,n),java.math.BigInteger.valueOf(kb.getInt(520)))); javax.crypto.Cipher c=javax.crypto.Cipher.getInstance("RSA/ECB/PKCS1Padding"); c.init(2,pk); byte[] m=c.doFinal(sig); signed=m.length==35&&Arrays.equals(Arrays.copyOfRange(m,15,35),tok);
        wr(o,"CNXN",0x01000000,4096,"device::".getBytes()); command=new String(rd(in,d).array(),"UTF-8"); if(effect!=null) effect.run(); wr(o,"OKAY",7,1,new byte[0]); wr(o,"WRTE",7,1,"Package com.tw.bt new state: x\n".getBytes()); rd(in,d); wr(o,"CLSE",7,1,new byte[0]);
      }catch(EOFException probe){}catch(java.net.SocketException closed){ if(ss.isClosed()) return; }catch(Throwable t){ bad=t; } } }
  void yes() throws Exception { android.app.AlertDialog d=(android.app.AlertDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog(); d.getButton(-1).performClick(); }
  @Test public void original() throws Exception { original(true); launch(); phone(); tap("Setup"); waitFor("Unit commands: closed"); tap("Turn original app off"); assertTrue(has("turn on USB debugging")); shot("33-closed");
    Unit u=new Unit(false); try{ tap("Check again"); waitFor("Unit commands: ready"); tap("Turn original app off"); yes(); waitFor("didn't work"); assertEquals(1,u.asks); assertNull(u.command); assertTrue(has("Original app: on")); } finally{ u.ss.close(); }
    u=new Unit(true); try{ u.effect=()->{ try{ original(false); }catch(Exception e){ throw new RuntimeException(e); } }; tap("Turn original app off"); yes(); try{ waitFor("Restart the unit now"); }catch(AssertionError e){ throw new AssertionError("cmd="+u.command+" key="+u.key+" bad="+u.bad+" "+e.getMessage()); } assertNull(""+u.bad,u.bad); assertEquals("shell:pm disable-user --user 0 com.tw.bt\0",u.command); shot("34-off");
      byte[] pk=java.nio.file.Files.readAllBytes(new File(a.getFilesDir(),"unit-shell-key").toPath()); try(FileOutputStream o=new FileOutputStream("out/key.der")){o.write(pk);} try(FileWriter w=new FileWriter("out/key.pub")){w.write(u.key.split(" ")[0]);}
      assertTrue(has("off after a restart")); r(769,8,0,null,null); assertFalse(TWUtil.sent.contains("46,1")); // the original still runs
      android.provider.Settings.Global.putInt(a.getContentResolver(),"boot_count",9); c.pause().stop().start().resume(); settle(); assertTrue(has("off, Bluetooth+ does its work")); r(769,0,0,null,null); assertTrue(TWUtil.sent.contains("46,0"));
      u.effect=()->{ try{ original(true); }catch(Exception e){ throw new RuntimeException(e); } }; tap("Turn original app back on"); yes(); waitFor("Restart the unit now"); assertEquals("shell:pm enable com.tw.bt\0",u.command); assertTrue(u.signed); assertEquals(1,u.asks); assertTrue(has("Original app: on")); } finally{ u.ss.close(); } }
  /** A tiny HTTP server, so the updater can be tested without the real internet. */
  static class Web extends Thread { final java.net.ServerSocket ss; volatile String manifest; volatile byte[] apk; volatile int apkHits; volatile boolean fail;
    Web() throws Exception { ss=new java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1")); setDaemon(true); start(); }
    int port(){ return ss.getLocalPort(); }
    public void run(){ while(true) try(java.net.Socket s=ss.accept()){ DataInputStream in=new DataInputStream(s.getInputStream()); StringBuilder h=new StringBuilder(); int b,prev=0; while((b=in.read())>=0){ h.append((char)b); if(prev=='\n'&&b=='\n') break; if(!(b=='\r')) prev=b; }
        String req=h.toString(); OutputStream o=s.getOutputStream(); byte[] body; String type;
        if(fail){ o.write("HTTP/1.0 500 Err\r\nContent-Length: 0\r\n\r\n".getBytes()); continue; }
        if(req.contains("update.txt")){ body=manifest.getBytes("UTF-8"); type="text/plain"; }
        else { apkHits++; body=apk; type="application/octet-stream"; }
        o.write(("HTTP/1.0 200 OK\r\nContent-Type: "+type+"\r\nContent-Length: "+body.length+"\r\n\r\n").getBytes()); o.write(body);
      }catch(java.net.SocketException e){ if(ss.isClosed()) return; }catch(Exception e){} } }
  static void point(String cls,String m,String url) throws Exception { java.lang.reflect.Field x=Class.forName("app.btplus.car."+cls).getDeclaredField(m); x.setAccessible(true); x.set(null,url); }
  @Test public void update() throws Exception { original(true); Web w=new Web(); try {
    String base="http://127.0.0.1:"+w.port()+"/"; point("Updater","manifest",base+"update.txt"); w.apk=new byte[40000]; new Random(1).nextBytes(w.apk);
    w.manifest="0\n0.0\n"+base+"x.apk\nOld."; launch(); tap("Setup"); waitFor("Check for updates"); tap("Check for updates"); waitFor("You have the latest version");
    w.fail=true; tap("Check for updates"); waitFor("the server said 500"); w.fail=false;
    w.manifest="99\n9.9\n"+base+"x.apk\nNew covers."; tap("Check for updates"); waitFor("9.9 is ready to install. New covers."); shot("35-update");
    w.fail=true; tap("Install 9.9"); waitFor("Couldn't download"); w.fail=false; assertNull(org.robolectric.Shadows.shadowOf(a).peekNextStartedActivity());
    tap("Install 9.9"); waitFor("installer to finish"); shot("36-installing"); assertEquals(1,w.apkHits); assertArrayEquals(w.apk,java.nio.file.Files.readAllBytes(new File(a.getFilesDir(),"update.apk").toPath()));
    Intent i=org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).getNextStartedActivity(); assertEquals("application/vnd.android.package-archive",i.getType()); assertEquals("content://"+a.getPackageName()+".updates/update.apk",i.getData().toString()); assertTrue((i.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
    android.content.ContentProvider p=Robolectric.buildContentProvider((Class<? extends android.content.ContentProvider>)Class.forName("app.btplus.car.UpdateFiles")).create("app.btplus.car.updates").get(); assertEquals(40000,p.openFile(i.getData(),"r").getStatSize());
    point("Updater","manifest","https://raw.githubusercontent.com/alsh3la/AndroidCar/main/releases/update.txt");
  } finally { w.ss.close(); } }
  static void picture(File f,int color,int w,int h) throws Exception { Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); Canvas k=new Canvas(b); k.drawColor(color); Paint p=new Paint(1); p.setColor(0xFFFFE8B0); k.drawCircle(w*0.62f,h*0.4f,h*0.25f,p); p.setColor(0x66000000); k.drawRect(0,h*0.7f,w,h,p); try(FileOutputStream o=new FileOutputStream(f)){ b.compress(Bitmap.CompressFormat.PNG,100,o); } }
  void song(File f,String title,String artist) throws Exception { f.getParentFile().mkdirs(); put(f,"x"); org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(org.robolectric.shadows.util.DataSource.toDataSource(f.getPath()),new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(200000,0));
    if(title!=null) org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(f.getPath(),7,title); if(artist!=null) org.robolectric.shadows.ShadowMediaMetadataRetriever.addMetadata(f.getPath(),2,artist); }
  /** The colour in the middle-left of the big cover on the page. */
  int pixel(View art){ Bitmap b=Bitmap.createBitmap(art.getWidth(),art.getHeight(),Bitmap.Config.ARGB_8888); art.draw(new Canvas(b)); return b.getPixel(b.getWidth()/8,b.getHeight()/4); }
  List<View> arts(View v,List<View> l){ if(v.getClass().getSimpleName().equals("ArtView")) l.add(v); if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++) arts(((ViewGroup)v).getChildAt(i),l); return l; }
  void color(int want,int which) throws Exception { int got=0; for(int i=0;i<60;i++){ settle(); shot("x"); List<View> l=arts(a.findViewById(android.R.id.content),new ArrayList<View>()); got=pixel(l.get(which<0?l.size()-1:which)); if(Math.abs(Color.red(got)-Color.red(want))<9&&Math.abs(Color.green(got)-Color.green(want))<9&&Math.abs(Color.blue(got)-Color.blue(want))<9) return; } fail(Integer.toHexString(got)+" not "+Integer.toHexString(want)); }
  @Test public void songs() throws Exception { for(String fn:new String[]{"SongLibrary","SongPlayer"}) point(fn,"instance",null); original(true); File root=Environment.getExternalStorageDirectory(), m=new File(root,"My MP3s");
    song(new File(m,"Amr Diab/01.mp3"),"Tamally Maak","Amr Diab"); picture(new File(m,"Amr Diab/cover.png"),0xFF883322,900,600); song(new File(m,"Fairuz/a.MP3"),"أنا لحبيبي","فيروز"); picture(new File(m,"Fairuz/Folder.png"),0xFF226688,500,500); song(new File(m,"Guest - Plain name.mp3"),null,null); put(new File(m,"notes.txt"),"x"); song(new File(m,".hidden.mp3"),null,null);
    launch(); phone(); r(769,8,0,null,null); tap("Songs"); shot("40-songs-empty"); tap("Choose a folder"); shot("41-drives"); tap("This unit"); tap("My MP3s"); shot("42-pick"); assertTrue(has("1 song here")); tap("Use this folder"); waitFor("3 songs"); waitFor("أنا لحبيبي"); assertTrue(has("Plain name")&&has("Guest")); color(0xFF883322,1); color(0xFF226688,2);
    TWUtil.sent.clear(); shot("43-songs"); tap("Play Tamally Maak"); assertEquals(Arrays.asList("20,1","40465,192,136","40448,136"),TWUtil.sent); color(0xFF883322,-1); assertNotNull(find(a.findViewById(android.R.id.content),"Pause file")); shot("44-playing-file"); r(769,0,0,null,null); assertNotNull(find(a.findViewById(android.R.id.content),"Pause file"));
    r(11,1,0,"+97333334444","Mum"); r(11,0,0,null,null); assertNotNull("resumes after a call",find(a.findViewById(android.R.id.content),"Pause file")); tap("Pause file"); assertNotNull(find(a.findViewById(android.R.id.content),"Play file")); tap("Play file"); tap("Next file"); shot("45-next");
    TWUtil.sent.clear(); tap("Music"); assertEquals(Arrays.asList(),TWUtil.sent); r(55,0,0,"TAMALLY MAAK (Live)","Amr Diab-#Album"); color(0xFF883322,0); shot("46-bt-cover"); r(55,0,0,"انا لحبيبى","فيروز-#x"); color(0xFF226688,0); shot("47-bt-arabic");
    r(769,8,0,null,null); tap("Songs"); assertNotNull("Bluetooth takes over",find(a.findViewById(android.R.id.content),"Play file"));
    File apart=new File(root,"Gone"); m.renameTo(apart); tap("Refresh"); waitFor("can't be read"); shot("48-gone"); }
  @Test public void online() throws Exception { for(String fn:new String[]{"SongLibrary","SongPlayer"}) point(fn,"instance",null); original(true); Web w=new Web(); try { String base="http://127.0.0.1:"+w.port()+"/"; File pic=new File("out/online.png"); picture(pic,0xFF337733,600,600); w.apk=java.nio.file.Files.readAllBytes(pic.toPath()); w.manifest="{\"results\":[{\"trackName\":\"Other\",\"artistName\":\"Me\",\"artworkUrl100\":\""+base+"wrong\"},{\"trackName\":\"Song (feat. You)\",\"artistName\":\"Me\",\"artworkUrl100\":\""+base+"art/100x100bb.jpg\"}]}"; point("Covers","search",base+"update.txt");
    launch(); phone(); r(55,0,0,"Song","Me-#Al"); for(int i=0;i<10;i++) settle(); assertEquals(0,w.apkHits); tap("Setup"); tap("Turn on online covers"); shot("49-online"); tap("Music"); color(0xFF337733,0); assertEquals(1,w.apkHits); shot("50-online-cover");
    r(55,0,0,"Missing","Me-#Al"); for(int i=0;i<20;i++) settle(); r(55,0,0,"Song","Me-#Al"); color(0xFF337733,0); assertEquals(1,w.apkHits); point("Covers","search","https://itunes.apple.com/search"); } finally { w.ss.close(); } }
  void snap(View v,String n) throws Exception { v.measure(View.MeasureSpec.makeMeasureSpec(800,1<<30),0); v.layout(0,0,800,v.getMeasuredHeight()); Bitmap b=Bitmap.createBitmap(800,v.getMeasuredHeight(),Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); try(FileOutputStream o=new FileOutputStream("out/"+n+".png")){ b.compress(Bitmap.CompressFormat.PNG,100,o);} }
  static void put(File f,String s) throws Exception { try(FileWriter w=new FileWriter(f)){w.write(s);} }
  String dump(View v){ StringBuilder b=new StringBuilder(); if(v instanceof TextView&&v.getVisibility()==0) b.append(((TextView)v).getText()).append('\n'); if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++) b.append(dump(((ViewGroup)v).getChildAt(i))); return b.toString(); }
  void waitFor(String s) throws Exception { for(int i=0;i<60;i++){ settle(); if(dump(a.findViewById(android.R.id.content)).contains(s)) return; } fail("never saw "+s+" in "+dump(a.findViewById(android.R.id.content))); }
  @Test public void demo() throws Exception { TWUtil.fail=true; launch(); tap("Setup"); tap("Demo"); tap("Music"); tap("Play"); tap("Next song"); shot("14-demo"); tap("Next song"); shot("15-demo-long"); tap("Phones"); tap("Search for phones"); org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(5)); settle(); tap("Pair"); org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(2)); settle(); assertNull(find(a.findViewById(android.R.id.content),"Connecting…")); assertNotNull(find(a.findViewById(android.R.id.content),"Demo: Guest phone")); shot("16-demo-paired"); tap("Setup"); tap("Demo a call"); shot("31-demo-call"); assertTrue(has("Ali Demo")); tap("Answer"); tick(1); tap("Hang up"); tick(1); assertTrue(has("Bluetooth check")); tap("Calls"); tap("Contacts"); tap("Copy from phone"); tick(3); shot("32-demo-contacts"); tap("Setup"); tap("Stop demo"); }
  void tick(int s) throws Exception { org.robolectric.shadows.ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(s)); settle(); }
}
