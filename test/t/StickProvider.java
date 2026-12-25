package t;
import android.database.*; import android.os.*; import android.provider.*; import android.provider.DocumentsContract.*; import java.io.*;
/** Stands in for Android's own provider of the files on a drive: "usb0:Music/a.mp3". */
public class StickProvider extends DocumentsProvider {
  static File drive; static int calls;
  /** Told about every new file. */
  static java.util.function.BiConsumer<String,File> made;
  File f(String id) { calls++; String p=id.substring(id.indexOf(':')+1); return p.isEmpty()?drive:new File(drive,p); }
  String id(File f) { return drive.getName()+":"+f.getPath().substring(drive.getPath().length()+1); }
  @Override public boolean onCreate() { return true; }
  @Override public Cursor queryRoots(String[] p) { return new MatrixCursor(new String[0]); }
  @Override public Cursor queryDocument(String id,String[] p) { return new MatrixCursor(new String[0]); }
  @Override public Cursor queryChildDocuments(String id,String[] p,String s) { return new MatrixCursor(new String[0]); }
  @Override public boolean isChildDocument(String parent,String id) { return id.startsWith(parent); }
  @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal s) throws FileNotFoundException { return ParcelFileDescriptor.open(f(id),ParcelFileDescriptor.parseMode(mode)); }
  @Override public String createDocument(String parent,String mime,String name) throws FileNotFoundException { File n=new File(f(parent),name); try { if(Document.MIME_TYPE_DIR.equals(mime)?!n.mkdir():!n.createNewFile()) throw new FileNotFoundException(); } catch(IOException e) { throw new FileNotFoundException(); }  if(made!=null) made.accept(id(n),n); return id(n); }
  @Override public String renameDocument(String id,String name) throws FileNotFoundException { File o=f(id), n=new File(o.getParentFile(),name); if(!o.renameTo(n)) throw new FileNotFoundException(); return id(n); }
  @Override public void deleteDocument(String id) throws FileNotFoundException { gone(f(id)); }
  void gone(File f) { File[] in=f.listFiles(); if(in!=null) for(File x:in) gone(x); f.delete(); }
}
