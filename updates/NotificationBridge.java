package com.local.messages;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.widget.Toast;
import java.util.*;

public class NotificationBridge extends NotificationListenerService {
    private static final String PREF="notification_bridge";
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE);}
    private static ComponentName component(Context c){return new ComponentName(c,NotificationBridge.class);}
    static boolean allowed(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        return nm!=null&&nm.isNotificationListenerAccessGranted(component(c));
    }
    static void configure(Activity a){
        String pkg=prefs(a).getString("source","");
        String status=pkg.isEmpty()?"لم يتم اختيار تطبيق مصدر":label(a,pkg)+" ("+pkg+")";
        new AlertDialog.Builder(a).setTitle("ربط إشعارات تطبيقك")
            .setMessage("المصدر: "+status+"\nالوصول إلى الإشعارات: "+(allowed(a)?"مسموح":"غير مسموح")+"\nتُحفظ الإشعارات النصية الجديدة من التطبيق المختار فقط على هذا الجهاز، كرسائل محلية وليست SMS. صلاحية أندرويد نفسها واسعة؛ لا نقرأ محتوى إشعارات التطبيقات الأخرى.")
            .setItems(new String[]{"اختيار التطبيق المصدر","فتح إعدادات الوصول إلى الإشعارات","إيقاف الربط"},(d,n)->{
                if(n==0)choose(a);
                else if(n==1)permission(a);
                else {prefs(a).edit().remove("source").remove("start").apply();Toast.makeText(a,"تم إيقاف الربط. الرسائل المحفوظة تبقى كما هي.",Toast.LENGTH_LONG).show();}
            }).setNegativeButton("إغلاق",null).show();
    }
    private static String label(Context c,String pkg){
        try{return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}
    }
    private static void choose(Activity a){
        PackageManager pm=a.getPackageManager();
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        TreeMap<String,String> choices=new TreeMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(launcher,0)){
            String pkg=info.activityInfo.packageName;
            if(pkg.equals(a.getPackageName()))continue;
            if((info.activityInfo.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)!=0)continue;
            choices.put(label(a,pkg)+" — "+pkg,pkg);
        }
        String[] names=choices.keySet().toArray(new String[0]);
        if(names.length==0){Toast.makeText(a,"لم تظهر تطبيقات مستقلة للاختيار",Toast.LENGTH_LONG).show();return;}
        new AlertDialog.Builder(a).setTitle("اختر تطبيقك الأساسي").setItems(names,(d,n)->{
            String pkg=choices.get(names[n]);
            new AlertDialog.Builder(a).setTitle("تأكيد المصدر").setMessage("ربط إشعارات "+names[n]+" الجديدة؟ سيتم حفظ النص محليًا مع اسم مصدره الحقيقي. يمكنك إيقاف الربط في أي وقت.").setNegativeButton("إلغاء",null).setPositiveButton("تأكيد",(x,w)->{
                prefs(a).edit().putString("source",pkg).putLong("start",System.currentTimeMillis()).apply();
                if(!allowed(a))permission(a);else Toast.makeText(a,"تم اختيار المصدر",Toast.LENGTH_SHORT).show();
            }).show();
        }).setNegativeButton("إلغاء",null).show();
    }
    private static void permission(Activity a){
        new AlertDialog.Builder(a).setTitle("السماح بالوصول إلى الإشعارات").setMessage("سيعرض أندرويد تحذيرًا لأن هذه الصلاحية تسمح بالوصول إلى إشعارات الجهاز. التطبيق سيستخدمها فقط لقراءة الإشعارات الجديدة من المصدر الذي اخترته. لا تُرسل البيانات خارج الجهاز. يمكنك سحب الصلاحية في أي وقت.").setNegativeButton("إلغاء",null).setPositiveButton("فتح الإعدادات",(d,n)->{
            try{a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(ActivityNotFoundException e){Toast.makeText(a,"إعداد الوصول غير متاح",Toast.LENGTH_SHORT).show();}
        }).show();
    }
    private final LinkedHashMap<String,String> seen=new LinkedHashMap<>();
    @Override public void onNotificationPosted(StatusBarNotification sbn){
        if(sbn==null)return;
        String source=prefs(this).getString("source","");
        if(source.isEmpty()||!source.equals(sbn.getPackageName())||source.equals(getPackageName())||sbn.getPostTime()<prefs(this).getLong("start",Long.MAX_VALUE))return;
        Notification n=sbn.getNotification();
        if(n==null||sbn.isOngoing()||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0||n.visibility==Notification.VISIBILITY_SECRET)return;
        Bundle e=n.extras;if(e==null)return;
        CharSequence title=e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body=e.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if(body==null||body.length()==0)body=e.getCharSequence(Notification.EXTRA_TEXT);
        String t=title==null?"":title.toString(),b=body==null?"":body.toString();
        if(t.trim().isEmpty()&&b.trim().isEmpty())return;
        String content=t.isEmpty()?b:b.isEmpty()||t.equals(b)?t:t+"\n"+b;
        String lower=content.toLowerCase(Locale.ROOT);
        if(lower.contains("otp")||lower.contains("verification code")||lower.contains("one-time")||lower.contains("رمز التحقق")||lower.contains("رمز الدخول")||lower.contains("رمز التأكيد")||lower.contains("كلمة المرور"))return;
        if(content.length()>32000)content=content.substring(0,32000);
        if(content.equals(seen.get(sbn.getKey())))return;
        seen.put(sbn.getKey(),content);
        if(seen.size()>256)seen.remove(seen.keySet().iterator().next());
        String app=label(this,source);
        String stored="إشعار محلي من "+app+" ("+source+")\n"+content;
        try(Store db=new Store(this)){
            long id=db.add(stored);
            Notices.show(this,true,app,content,id);
            sendBroadcast(new Intent("com.local.messages.REFRESH").setPackage(getPackageName()));
        }catch(RuntimeException ignored){}
    }
}
