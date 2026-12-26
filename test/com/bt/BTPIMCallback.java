package com.bt;
import android.os.*;
/** Stands in for the callback of an NWD unit's Bluetooth app. The numbers are made up on purpose. */
public interface BTPIMCallback extends IInterface {
  void onGetContact(String name, String number) throws RemoteException;
  void onGetCallLog(int type, String name, String number, String extra) throws RemoteException;
  void onGetA2dpProgress(int a, int b) throws RemoteException;
  abstract class Stub extends Binder implements BTPIMCallback { static final int TRANSACTION_onGetContact=5, TRANSACTION_onGetCallLog=7, TRANSACTION_onGetA2dpProgress=9; }
}
