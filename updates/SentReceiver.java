package com.local.messages;
import android.app.Activity;import android.content.*;import android.net.Uri;
public class SentReceiver extends BroadcastReceiver {
    public void onReceive(Context c,Intent i){
        if(!Store.isDefault(c))return;String row=i.getStringExtra("row");if(row==null)return;
        int part=i.getIntExtra("part",-1),total=i.getIntExtra("total",0);if(part<0||part>=total||total>20)return;
        SharedPreferences p=c.getSharedPreferences("sms_parts",0);String key=row+":";
        if(p.contains(key+part))return;
        int done=p.getInt(key+"done",0)+1;boolean failed=p.getBoolean(key+"failed",false)||getResultCode()!=Activity.RESULT_OK;
        p.edit().putBoolean(key+part,true).putInt(key+"done",done).putBoolean(key+"failed",failed).commit();
        if(done==total){try{SendSms.update(c,Uri.parse(row),!failed);}catch(RuntimeException ignored){}}
        c.sendBroadcast(new Intent("com.local.messages.REFRESH").setPackage(c.getPackageName()));
    }
}