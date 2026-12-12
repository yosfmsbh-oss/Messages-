package com.local.messages;
import android.app.*;import android.content.*;import android.os.Build;import android.media.RingtoneManager;import android.Manifest;import android.content.pm.PackageManager;import android.net.Uri;
final class Notices {
    static void show(Context c,boolean local,String title,String body,long id){
        showInternal(c,local,title,body,id,null);
    }
    static void showForwarded(Context c,String source,String heading,String body,long id){
        String attribution="إشعار من "+source;
        String displayTitle=heading.trim().isEmpty()?source:heading;
        String displayBody=body.trim().isEmpty()?attribution:attribution+" · "+body;
        showInternal(c,true,displayTitle,displayBody,id,attribution);
    }
    private static void showInternal(Context c,boolean local,String title,String body,long id,String attribution){
        if(!local&&Extras.blocked(c,title))return;
        String channel=local?"local":"sms";NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(channel,local?"رسائل التطبيق":"الرسائل النصية SMS",NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),null);ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);nm.createNotificationChannel(ch);
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).setData(Uri.parse("localmessages://open/"+channel+"/"+id)).putExtra("open_message_id",id).putExtra("open_local",local);
        PendingIntent pi=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,channel).setSmallIcon(R.drawable.ic_messages).setContentTitle(attribution!=null?title:(local?"رسالة محلية · ":"SMS · ")+title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(pi).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_MESSAGE).build();nm.notify(channel,(int)(id&0x7fffffff),n);
    }
}