package com.local.messages;
import android.app.Activity;import android.content.*;import android.net.Uri;
public class DeliveryReceiver extends BroadcastReceiver {
    public void onReceive(Context c,Intent i){
        if(!Store.isDefault(c)||getResultCode()!=Activity.RESULT_OK)return;
        String row=i.getStringExtra("row");int part=i.getIntExtra("part",-1),total=i.getIntExtra("total",0);
        if(row==null||part<0||part>=total||total>20)return;
        long id;try{id=ContentUris.parseId(Uri.parse(row));}catch(RuntimeException e){return;}
        SharedPreferences p=c.getSharedPreferences("sms_delivery",0);String key="part:"+id+":";
        if(p.contains(key+part))return;
        int count=p.getInt(key+"count",0)+1;
        SharedPreferences.Editor ed=p.edit().putBoolean(key+part,true).putInt(key+"count",count);
        if(count==total)ed.putBoolean("delivered:"+id,true);ed.apply();
        c.sendBroadcast(new Intent("com.local.messages.REFRESH").setPackage(c.getPackageName()));
    }
}