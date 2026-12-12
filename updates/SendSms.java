package com.local.messages;
import android.app.*;import android.content.*;import android.net.Uri;import android.provider.Telephony;import android.telephony.*;import java.util.*;

final class SendSms {
    static SmsManager manager(Context c,int sub){return SubscriptionManager.isValidSubscriptionId(sub)?(android.os.Build.VERSION.SDK_INT>=31?c.getSystemService(SmsManager.class).createForSubscriptionId(sub):SmsManager.getSmsManagerForSubscriptionId(sub)):c.getSystemService(SmsManager.class);}
    static void send(Context c,String addr,String body){send(c,addr,body,c.getSharedPreferences("conversation_settings",0).getInt("sms_sim",-1));}
    static void send(Context c,String addr,String body,int sub){
        if(!Store.isDefault(c))throw new IllegalStateException("عيّن التطبيق كافتراضي أولاً");
        if(addr==null||!addr.matches("[+]?[0-9]{3,20}")||body==null||body.trim().isEmpty())throw new IllegalArgumentException("تحقق من الرقم والنص");
        SmsManager m=manager(c,sub);ArrayList<String> parts=m.divideMessage(body);
        if(parts.size()>20)throw new IllegalArgumentException("الحد الأقصى 20 جزءًا");
        ContentValues v=new ContentValues();v.put("address",addr);v.put("body",body);v.put("date",System.currentTimeMillis());v.put("read",1);v.put("type",Telephony.Sms.MESSAGE_TYPE_OUTBOX);if(sub>=0)v.put("sub_id",sub);
        Uri row=c.getContentResolver().insert(Telephony.Sms.Outbox.CONTENT_URI,v);if(row==null)throw new IllegalStateException("تعذر حفظ الرسالة");
        ArrayList<PendingIntent> callbacks=new ArrayList<>(),delivery=new ArrayList<>();for(int n=0;n<parts.size();n++){
            Intent i=new Intent(c,SentReceiver.class).setData(row.buildUpon().appendQueryParameter("part",Integer.toString(n)).build()).putExtra("row",row.toString()).putExtra("part",n).putExtra("total",parts.size());
            callbacks.add(PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
            Intent d=new Intent(c,DeliveryReceiver.class).setData(row.buildUpon().appendQueryParameter("delivery",Integer.toString(n)).build()).putExtra("row",row.toString()).putExtra("part",n).putExtra("total",parts.size());delivery.add(PendingIntent.getBroadcast(c,0,d,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        }
        try{if(parts.size()==1)m.sendTextMessage(addr,null,body,callbacks.get(0),delivery.get(0));else m.sendMultipartTextMessage(addr,null,parts,callbacks,delivery);}catch(RuntimeException e){update(c,row,false);throw e;}
    }
    static String deliveryLabel(Context c,long id){return c.getSharedPreferences("sms_delivery",0).getBoolean("delivered:"+id,false)?"تم التسليم":"مرسلة";}
    static void update(Context c,Uri row,boolean ok){ContentValues v=new ContentValues();v.put("type",ok?Telephony.Sms.MESSAGE_TYPE_SENT:Telephony.Sms.MESSAGE_TYPE_FAILED);c.getContentResolver().update(row,v,null,null);}
}
