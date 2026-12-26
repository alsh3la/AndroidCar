package com.bt;
import android.os.*; import java.util.*;
/** Stands in for the Bluetooth service of an NWD unit. */
public interface BTFeature extends IInterface {
  boolean isConnectHFP(); boolean isConnectA2DP(); boolean isBTMusicPlaying(); boolean playControl(int c); boolean dial_BC(String n); boolean answerCall(); boolean cancelCall();
  boolean sendDTMF(char c); int getCallState(); BTDevice getConnectDevice(); boolean getContact_CB(); boolean getCallLog_CB(); void loadContactFromPhone(); String getLocalDeviceName(); String getPinCode();
  void setPinCode(String p); boolean disConnectDevice_BC(); void registPIMCallback(BTPIMCallback c); void unregistPIMCallback(BTPIMCallback c); void setBtMusicMute(boolean m); void queryA2dpId3Info(); int changeSoundChannel(); void btReset(); boolean deletePairDeviceRecord(int i);
  abstract class Stub extends Binder implements BTFeature { static final int TRANSACTION_dial_BC=13; public Stub(){ attachInterface(this,"com.bt.BTFeature"); } public IBinder asBinder(){ return this; }
    public static BTFeature asInterface(IBinder b){ return (BTFeature)b.queryLocalInterface("com.bt.BTFeature"); } }
  class Fake extends Stub { public final List<String> got=Collections.synchronizedList(new ArrayList<String>()); public boolean linked, plays; public int call, many; public IBinder ear;
    public void tell(int code,Object... v){ Parcel p=Parcel.obtain(), r=Parcel.obtain(); p.writeInterfaceToken("com.bt.BTPIMCallback"); for(Object o:v) if(o instanceof Integer) p.writeInt((Integer)o); else p.writeString((String)o); try{ ear.transact(code,p,r,0); r.readException(); }catch(RemoteException e){ throw new RuntimeException(e); } }
    boolean g(String s){ got.add(s); return true; }
    public boolean isConnectHFP(){ return linked; } public boolean isConnectA2DP(){ return linked; } public boolean isBTMusicPlaying(){ return plays; }
    /** Keys 6 and 8 wind the song by 15 seconds here, and 5 stops it. */
    public boolean winds=true; private long at=100000, since; public int place(){ return (int)((at+(plays?SystemClock.elapsedRealtime()-since:0))/1000); } public void place(int s){ at=s*1000L; since=SystemClock.elapsedRealtime(); if(ear!=null) tell(9,267,s); }
    public boolean playControl(int c){ int p=place(); if(c==0) plays=!plays; if(c==5) plays=false; if(winds&&c==6) p+=15; if(winds&&c==8) p-=15; place(p); return g("play "+c); } public boolean dial_BC(String n){ return g("dial "+n); } public boolean answerCall(){ return g("answer"); } public boolean cancelCall(){ return g("cancel"); }
    public boolean sendDTMF(char c){ return g("tone "+c); } public int getCallState(){ return call; } public BTDevice getConnectDevice(){ return linked?new BTDevice():null; }
    public boolean getContact_CB(){ for(int i=0;i<many;i++) tell(5,"Person "+(i*7919%many)+" محمد","+9733"+(1000000+i)); tell(5,"Mum","+97333334444"); tell(5,"محمد","+97333335555"); tell(5,"Mum","+97333334444"); return g("contacts"); }
    public boolean getCallLog_CB(){ tell(7,0,"Mum","+97333334444",""); tell(7,1,"Work","","+97311112222"); tell(7,2,null,"+97399998888",""); return g("log"); }
    public void loadContactFromPhone(){ g("load"); } public String getLocalDeviceName(){ return "NWD-BT"; } public String getPinCode(){ return "0000"; } public void setPinCode(String p){ g("pin "+p); } public boolean disConnectDevice_BC(){ return g("disconnect"); }
    public void registPIMCallback(BTPIMCallback c){ ear=c.asBinder(); g("listen"); } public void unregistPIMCallback(BTPIMCallback c){ g("unlisten"); } public void setBtMusicMute(boolean m){ g("mute "+m); } public void queryA2dpId3Info(){ g("song?"); } public int changeSoundChannel(){ g("channel"); return 0; }
    public void btReset(){ g("RESET"); } public boolean deletePairDeviceRecord(int i){ return g("DELETE"); } }
}
