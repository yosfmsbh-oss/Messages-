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
    private static volatile boolean connected=false;
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE);}
    private static ComponentName component(Context c){return new ComponentName(c,NotificationBridge.class);}
    static Set<String> sources(Context c){
        android.content.SharedPreferences p=prefs(c);
        Set<String> out=new LinkedHashSet<>();
        Set<String> saved=p.getStringSet("sources",null);
        if(saved!=null)out.addAll(saved);
        String legacy=p.getString("source","");
        if(!legacy.isEmpty()){out.add(legacy);p.edit().putStringSet("sources",new LinkedHashSet<>(out)).remove("source").apply();}
        return out;
    }
    private static void saveSources(Context c,Set<String> set){
        android.content.SharedPreferences.Editor e=prefs(c).edit().putStringSet("sources",new LinkedHashSet<>(set)).remove("source");
        if(set.isEmpty())e.remove("start");
        e.apply();
    }
    static boolean allowed(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        return nm!=null&&nm.isNotificationListenerAccessGranted(component(c));
    }
    static void configure(Activity a){
        Set<String> srcs=sources(a);
        StringBuilder names=new StringBuilder();
        for(String sp:srcs){if(names.length()>0)names.append("، ");names.append(label(a,sp));}
        String status=srcs.isEmpty()?"لم يتم اختيار تطبيقات مصدر":srcs.size()+" تطبيق: "+names;
        boolean granted=allowed(a);
        android.widget.ScrollView scroll=new android.widget.ScrollView(a);
        android.widget.LinearLayout content=new android.widget.LinearLayout(a);
        content.setOrientation(android.widget.LinearLayout.VERTICAL);
        content.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        int padding=Math.round(20*a.getResources().getDisplayMetrics().density);
        content.setPadding(padding,padding/2,padding,padding/2);
        scroll.addView(content);
        android.widget.TextView description=new android.widget.TextView(a);
        description.setTextSize(15);
        description.setText("المصادر: "+status+"\nالوصول إلى الإشعارات: "+(granted?"مسموح":"غير مسموح")+"\n\nتُحفظ الإشعارات النصية الجديدة من التطبيقات المختارة فقط على هذا الجهاز، كرسائل محلية وليست SMS. صلاحية أندرويد نفسها واسعة؛ لا نقرأ محتوى إشعارات أي تطبيق آخر.");
        content.addView(description,new android.widget.LinearLayout.LayoutParams(-1,-2));
        android.widget.TextView diagnostics=new android.widget.TextView(a);
        diagnostics.setTextSize(14);
        String state=!granted?"غير مصرح":connected?"متصلة":"غير متصلة";
        long last=prefs(a).getLong("last_saved",0);
        boolean canNotify=a.getSystemService(NotificationManager.class).areNotificationsEnabled();
        diagnostics.setText("\nحالة الخدمة: "+state+"\nإشعارات تطبيق الرسائل: "+(canNotify?"مسموحة":"متوقفة")+"\nآخر نتيجة: "+prefs(a).getString("last_status","لم يصل إشعار جديد من المصدر بعد")+"\nآخر رسالة محفوظة: "+(last==0?"لا توجد":java.text.DateFormat.getDateTimeInstance().format(new Date(last))));
        content.addView(diagnostics,new android.widget.LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=new Ui.Dlg(a).setTitle("ربط إشعارات تطبيقك").setView(scroll).setNegativeButton("إغلاق",null).create();
        addOption(a,content,srcs.isEmpty()?"١. اختيار التطبيقات المصدر":"إضافة أو إزالة تطبيقات",()->{dialog.dismiss();choose(a);});
        addOption(a,content,granted?"إدارة صلاحية الوصول إلى الإشعارات":"٢. السماح بالوصول إلى الإشعارات",()->{dialog.dismiss();permission(a);});
        addOption(a,content,"تحديث حالة الربط",()->{dialog.dismiss();checkConnection(a);configure(a);});
        addOption(a,content,"اختبار حفظ رسالة محلية",()->{dialog.dismiss();try(Store db=new Store(a)){String body="اختبار محلي — لم يصدر من التطبيق الأساسي وليس SMS.";long id=db.add(body);Notices.show(a,true,"اختبار الرسائل",body,id);Toast.makeText(a,"تم حفظ رسالة الاختبار؛ افحص صندوق الوارد",Toast.LENGTH_LONG).show();a.sendBroadcast(new Intent("com.local.messages.REFRESH").setPackage(a.getPackageName()));}catch(RuntimeException e){Toast.makeText(a,"تعذر حفظ رسالة الاختبار",Toast.LENGTH_LONG).show();}});
        if(!srcs.isEmpty())addOption(a,content,"إيقاف الربط عن كل التطبيقات",()->{
            dialog.dismiss();
            saveSources(a,new LinkedHashSet<>());
            new Ui.Dlg(a).setTitle("تم إيقاف الربط").setMessage("الرسائل المحفوظة تبقى كما هي. يمكنك أيضًا سحب صلاحية الوصول إلى الإشعارات من إعدادات أندرويد.").setNegativeButton("إغلاق",null).setPositiveButton("إدارة الصلاحية",(d,w)->permission(a)).show();
        });
        dialog.show();
        boolean dark=isDark(a);float d=a.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable card=new android.graphics.drawable.GradientDrawable();
        card.setColor(android.graphics.Color.parseColor(dark?"#2B2B30":"#F0F4F9"));card.setCornerRadius(28*d);
        dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(card,Math.round(16*d)));
        dialog.getWindow().getDecorView().setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(android.graphics.Color.parseColor(dark?"#A8C7FA":"#0B57D0"));
    }
    private static boolean isDark(Activity a){
        return (a.getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
    private static void addOption(Activity a,android.widget.LinearLayout content,String title,Runnable action){
        android.widget.Button button=new android.widget.Button(a);
        button.setText(title);button.setTextSize(15);button.setAllCaps(false);
        boolean dark=isDark(a);float d=a.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
        pill.setColor(android.graphics.Color.parseColor(dark?"#004A77":"#D3E3FD"));pill.setCornerRadius(24*d);
        button.setBackground(pill);button.setStateListAnimator(null);button.setMinHeight(Math.round(48*d));
        button.setTextColor(android.graphics.Color.parseColor(dark?"#C2E7FF":"#041E49"));
        button.setOnClickListener(v->action.run());
        android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=Math.round(8*a.getResources().getDisplayMetrics().density);
        content.addView(button,lp);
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
        final Set<String> current=sources(a);
        final boolean[] checked=new boolean[names.length];
        for(int i=0;i<names.length;i++)checked[i]=current.contains(choices.get(names[i]));
        new Ui.Dlg(a).setTitle("اختر التطبيقات المصدر (يمكن أكثر من تطبيق)").setMultiChoiceItems(names,checked,(d,n,on)->checked[n]=on)
        .setNegativeButton("إلغاء",null)
        .setPositiveButton("حفظ",(d,w)->{
            Set<String> chosen=new LinkedHashSet<>();
            for(int i=0;i<names.length;i++)if(checked[i])chosen.add(choices.get(names[i]));
            // keep previously saved sources that are no longer listed (e.g. uninstalled/hidden), unless user cleared all
            for(String old:current)if(!choices.containsValue(old))chosen.add(old);
            boolean added=!current.containsAll(chosen);
            saveSources(a,chosen);
            if(chosen.isEmpty()){Toast.makeText(a,"تم إيقاف الربط",Toast.LENGTH_SHORT).show();configure(a);return;}
            // only reset the "new notifications only" cutoff when new apps were added
            android.content.SharedPreferences.Editor e=prefs(a).edit().putString("last_status","بانتظار إشعار جديد من المصادر");
            if(added)e.putLong("start",System.currentTimeMillis());
            else if(!prefs(a).contains("start"))e.putLong("start",System.currentTimeMillis());
            e.apply();
            if(!allowed(a))permission(a);else {checkConnection(a);configure(a);}
        }).show();
    }
    private static void permission(Activity a){
        new Ui.Dlg(a).setTitle("السماح بالوصول إلى الإشعارات").setMessage("سيعرض أندرويد تحذيرًا لأن هذه الصلاحية تسمح بالوصول إلى إشعارات الجهاز. التطبيق سيستخدمها فقط لقراءة الإشعارات الجديدة من المصدر الذي اخترته. لا تُرسل البيانات خارج الجهاز. يمكنك سحب الصلاحية في أي وقت.").setNegativeButton("إلغاء",null).setPositiveButton("فتح الإعدادات",(d,n)->{
            try{a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(ActivityNotFoundException e){Toast.makeText(a,"إعداد الوصول غير متاح",Toast.LENGTH_SHORT).show();}
        }).show();
    }
    static void checkConnection(Context c){
        if(allowed(c)&&!connected&&!sources(c).isEmpty()){
            try{NotificationListenerService.requestRebind(component(c));}catch(RuntimeException ignored){}
        }
    }
    @Override public void onListenerConnected(){super.onListenerConnected();connected=true;}
    @Override public void onListenerDisconnected(){connected=false;super.onListenerDisconnected();}
    private void outcome(String message){prefs(this).edit().putString("last_status",message).apply();}
    private final LinkedHashMap<String,String> seen=new LinkedHashMap<>();
    private final HashSet<String> hidden=new HashSet<>();
    @Override public void onNotificationRemoved(StatusBarNotification sbn){if(sbn!=null&&sources(this).contains(sbn.getPackageName())&&!hidden.remove(sbn.getKey()))seen.remove(sbn.getKey());}
    @Override public void onNotificationPosted(StatusBarNotification sbn){
        if(sbn==null)return;
        String source=sbn.getPackageName();
        if(source==null||source.equals(getPackageName())||!sources(this).contains(source)||!allowed(this))return;
        if(sbn.getPostTime()<prefs(this).getLong("start",Long.MAX_VALUE)){outcome("إشعار قديم؛ أرسل إشعارًا جديدًا للاختبار");return;}
        Notification n=sbn.getNotification();
        if(n==null||sbn.isOngoing()||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0||n.visibility==Notification.VISIBILITY_SECRET){outcome("تم تجاهل إشعار مستمر أو تجميعي أو سري");return;}
        Bundle e=n.extras;if(e==null){outcome("لا يوجد نص متاح في الإشعار");return;}
        CharSequence title=e.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body=e.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if(body==null||body.length()==0)body=e.getCharSequence(Notification.EXTRA_TEXT);
        if(body==null||body.length()==0){
            CharSequence[] lines=e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if(lines!=null){StringBuilder joined=new StringBuilder();for(CharSequence line:lines){if(line==null||line.length()==0)continue;if(joined.length()>0)joined.append('\n');joined.append(line);if(joined.length()>32000)break;}body=joined;}
        }
        String t=title==null?"":title.toString(),b=body==null?"":body.toString();
        if(t.trim().isEmpty()&&b.trim().isEmpty()){outcome("الإشعار لا يحتوي على نص متاح");return;}
        String content=t.isEmpty()?b:b.isEmpty()||t.equals(b)?t:t+"\n"+b;
        String lower=content.toLowerCase(Locale.ROOT);
        if(lower.contains("otp")||lower.contains("verification code")||lower.contains("one-time")||lower.contains("نبننبنبق")||lower.contains("رمنبز الدخننمول")||lower.contains("ههب مهبههب")||lower.contains("كلننبهقنور")){outcome("تم تجاهل محتوى قد يكون حساسًا");return;}
        if(content.length()>32000)content=content.substring(0,32000);
        if(content.equals(seen.get(sbn.getKey()))){outcome("تم تجاهل إشعار متكرر");return;}
        String app=label(this,source);
        String stored="إشعار محلي من "+app+" ("+source+")\n"+content;
        try(Store db=new Store(this)){
            long id=db.add(stored);
            seen.put(sbn.getKey(),content);
            if(seen.size()>256)seen.remove(seen.keySet().iterator().next());
            prefs(this).edit().putLong("last_saved",System.currentTimeMillis()).putString("last_status","تم حفظ إشعار المصدر كرسالة محلية").apply();
            sendBroadcast(new Intent("com.local.messages.REFRESH").setPackage(getPackageName()));
            try{
                Notices.showForwarded(this,app,t,b,id);
                NotificationManager nm=getSystemService(NotificationManager.class);
                if(nm!=null&&nm.areNotificationsEnabled()){
                    hidden.add(sbn.getKey());
                    cancelNotification(sbn.getKey());
                }
            }catch(RuntimeException ex){outcome("تم الحفظ لكن تعذر عرض التنبيه");}
        }catch(RuntimeException ex){outcome("تعذر حفظ الرسالة في قاعدة البيانات");}
    }
}
