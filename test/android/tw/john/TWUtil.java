package android.tw.john;
import android.os.Handler; import android.os.Message; import java.util.*;
/** Test stand-in for the unit's class: answers like the module. */
public class TWUtil {
  public static class TWObject { public Object obj3, obj4; public TWObject(Object a,Object b){obj3=a;obj4=b;} }
  public static final List<String> sent=Collections.synchronizedList(new ArrayList<String>());
  public static Handler h; public static boolean fail; public static int path;
  public TWUtil(int ch){ sent.add("ch"+ch); }
  public int open(short[] ids,int baud){ return fail?-1:0; }
  public void start(){}
  public void stop(){}
  public void close(){ sent.add("closed"); }
  public void removeHandler(String n){}
  public void addHandler(String n,Handler x){ h=x; }
  public int write(int a){ sent.add(""+a); return a==63488?path:0; }
  public int write(int a,int b){ sent.add(a+","+b); return 0; }
  public int write(int a,int b,int c){ sent.add(a+","+b+","+c); return 0; }
  public int write(int a,int b,int c,Object d,Object e){ sent.add(a+","+b+","+c+","+d); return 0; }
  public int write(int a,int b,int c,Object d){ sent.add(a+","+b+",b"+((byte[])d).length); return 0; }
  public static void reply(int w,int a,int b,Object x,Object y){ Message m=h.obtainMessage(w,a,b,x==null&&y==null?null:new TWObject(x,y)); h.sendMessage(m); }
}
