package android.tw.john;
import android.os.Handler; import android.os.Message; import java.util.*;
/** Test stand-in for the unit's class: answers like the module. */
public class TWUtil {
  public static class TWObject { public Object obj3, obj4; public TWObject(Object a,Object b){obj3=a;obj4=b;} }
  public static final List<String> sent=Collections.synchronizedList(new ArrayList<String>());
  public static Handler h; public static boolean fail; public static int path;
  /** The second line, on which the A/C test listens to the car. */
  public static Handler car;
  public TWUtil(){ sent.add("car"); }
  public int open(short[] ids){ return fail?-1:0; }
  public static void fromCar(int kind,int... b){ byte[] d=new byte[b.length]; for(int i=0;i<d.length;i++) d[i]=(byte)b[i]; Handler x=car; if(x!=null) x.sendMessage(x.obtainMessage(1281,kind,d.length,d)); }
  public TWUtil(int ch){ sent.add("ch"+ch); }
  public int open(short[] ids,int baud){ return fail?-1:0; }
  public void start(){}
  public void stop(){}
  public void close(){ sent.add("closed"); }
  public void removeHandler(String n){}
  public void addHandler(String n,Handler x){ if(n.endsWith("Car")) car=x; else h=x; }
  public int write(int a){ sent.add(""+a); return a==63488?path:0; }
  public int write(int a,int b){ sent.add(a+","+b); return 0; }
  public int write(int a,int b,int c){ sent.add(a+","+b+","+c); return 0; }
  public int write(int a,int b,int c,Object d,Object e){ sent.add(a+","+b+","+c+","+d); return 0; }
  public int write(int a,int b,int c,Object d){ sent.add(a+","+b+",b"+((byte[])d).length); return 0; }
  public static void reply(int w,int a,int b,Object x,Object y){ Message m=h.obtainMessage(w,a,b,x==null&&y==null?null:new TWObject(x,y)); h.sendMessage(m); }
}
