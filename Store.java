package com.local.messages;
import android.content.*; import android.database.Cursor; import android.database.sqlite.*; import android.provider.Telephony; import android.app.role.RoleManager; import android.os.Build; import java.util.*;
final class Store extends SQLiteOpenHelper {
    Store(Context c){super(c,"local_messages.db",null,1);}
    public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE local_messages (_id INTEGER PRIMARY KEY AUTOINCREMENT, body TEXT NOT NULL, date INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0)");}
    public void onUpgrade(SQLiteDatabase db,int a,int b){}
    static boolean isDefault(Context c){
        if(Build.VERSION.SDK_INT>=29){
            RoleManager rm=c.getSystemService(RoleManager.class);
            if(rm!=null&&rm.isRoleAvailable(RoleManager.ROLE_SMS))return rm.isRoleHeld(RoleManager.ROLE_SMS);
        }
        return c.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(c));
    }
    long add(String body){ContentValues v=new ContentValues();v.put("body",body);v.put("date",System.currentTimeMillis());return getWritableDatabase().insertOrThrow("local_messages",null,v);}
    void mark(long id){ContentValues v=new ContentValues();v.put("read",1);getWritableDatabase().update("local_messages",v,"_id=?",new String[]{Long.toString(id)});}
    static final class Item {long id,date;String address,body;boolean local,read;int type; Item(long i,long d,String a,String b,boolean l,boolean r,int t){id=i;date=d;address=a;body=b;local=l;read=r;type=t;}}
    List<Item> list(Context c,int filter){List<Item> rows=new ArrayList<>();if(filter!=1){try(Cursor q=getReadableDatabase().query("local_messages",null,null,null,null,null,"date DESC")){while(q.moveToNext())rows.add(new Item(q.getLong(0),q.getLong(2),"التطبيق الأساسي",q.getString(1),true,q.getInt(3)!=0,0));}}
        if(filter!=2 && isDefault(c)){try(Cursor q=c.getContentResolver().query(Telephony.Sms.CONTENT_URI,new String[]{"_id","date","address","body","read","type"},null,null,"date DESC")){if(q!=null)while(q.moveToNext())rows.add(new Item(q.getLong(0),q.getLong(1),q.getString(2),q.getString(3),false,q.getInt(4)!=0,q.getInt(5)));}catch(SecurityException ignored){}}
        rows.sort((a,b)->Long.compare(b.date,a.date));return rows;}
    List<Item> thread(Context c,String key){
        List<Item> rows=new ArrayList<>();
        if("local".equals(key))return list(c,2);
        if(!key.startsWith("sms:")||!isDefault(c))return rows;
        String address=key.substring(4);
        try(Cursor q=c.getContentResolver().query(Telephony.Sms.CONTENT_URI,new String[]{"_id","date","address","body","read","type"},address.isEmpty()?"(address IS NULL OR address=?)":"address=?",new String[]{address},"date DESC LIMIT 300")){
            if(q!=null)while(q.moveToNext())rows.add(new Item(q.getLong(0),q.getLong(1),q.getString(2),q.getString(3),false,q.getInt(4)!=0,q.getInt(5)));
        }catch(SecurityException ignored){}
        return rows;
    }
}
