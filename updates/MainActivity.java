package com.local.messages;

import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Telephony;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private int bg,panel,ink,muted,accent,soft,onAccent;
    private LinearLayout root, rows, filters;
    private ScrollView scroller;
    private SharedPreferences prefs;
    private String active=null, query="";
    private int filter=0;
    private boolean registered=false, observing=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refreshUi=()->{if(active==null)renderHomeRows();else renderThread();};
    private void refreshLater(){handler.removeCallbacks(refreshUi);handler.postDelayed(refreshUi,120);}
    private final BroadcastReceiver refresh=new BroadcastReceiver(){public void onReceive(Context c,Intent i){refreshLater();}};
    private final ContentObserver observer=new ContentObserver(handler){public void onChange(boolean self){refreshLater();}};
    private int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private int color(String x){return Color.parseColor(x);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private GradientDrawable shape(int c,int r){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(r));return d;}
    private TextView text(String s,int size,int c,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(c);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private TextView button(String s,Runnable r,boolean filled){TextView t=text(s,14,filled?onAccent:accent,true);t.setGravity(Gravity.CENTER);t.setMinHeight(dp(48));t.setPadding(dp(14),dp(8),dp(14),dp(8));t.setBackground(shape(filled?accent:soft,23));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->r.run());return t;}
    private void gap(LinearLayout l,int n){l.addView(new View(this),new LinearLayout.LayoutParams(1,dp(n)));}
    private void add(LinearLayout l,View v,int bottom){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(bottom);l.addView(v,p);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private boolean flag(String name,String key){return prefs.getBoolean(name+":"+key,false);}
    private void toggle(String name,String key){prefs.edit().putBoolean(name+":"+key,!flag(name,key)).apply();}
    private String key(Store.Item m){return m.local?"local":"sms:"+(m.address==null?"":m.address);}
    private String title(Store.Item m){return m.local?"التطبيق الأساسي":m.address==null||m.address.isEmpty()?"مرسل غير معروف":m.address;}
    private String time(long t){return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(t));}
    private String status(Store.Item m){if(m.local)return "رسالة محلية • ليست SMS";switch(m.type){case Telephony.Sms.MESSAGE_TYPE_SENT:return "SMS • مرسلة";case Telephony.Sms.MESSAGE_TYPE_FAILED:return "SMS • تعذر الإرسال";case Telephony.Sms.MESSAGE_TYPE_OUTBOX:return "SMS • قيد الإرسال";case Telephony.Sms.MESSAGE_TYPE_DRAFT:return "SMS • مسودة";default:return "SMS • واردة";}}
    private List<Store.Item> all(){try(Store db=new Store(this)){return db.list(this,0);}}
    private List<Store.Item> thread(String k){List<Store.Item> out=new ArrayList<>();for(Store.Item m:all())if(key(m).equals(k))out.add(m);return out;}
    @Override public void onCreate(Bundle state){
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        if(dark)setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        bg=color(dark?"#101719":"#F6F9F9");panel=color(dark?"#1B2528":"#FFFFFF");ink=color(dark?"#E5EFF0":"#172B30");muted=color(dark?"#A9BEC1":"#53676C");accent=color(dark?"#8BD8CD":"#176B63");soft=color(dark?"#263D3D":"#E2F0ED");onAccent=color(dark?"#102825":"#FFFFFF");
        prefs=getSharedPreferences("conversation_settings",MODE_PRIVATE);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        home();handleIntent(getIntent());
    }
    private void base(){
        root=vertical();root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setBackgroundColor(bg);root.setPadding(dp(16),dp(12),dp(16),dp(12));setContentView(root);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(16)+a.left,dp(12)+a.top,dp(16)+a.right,dp(12)+a.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();}
    }
    private void scrollArea(){scroller=new ScrollView(this);scroller.setFillViewport(true);rows=vertical();scroller.addView(rows);root.addView(scroller,new LinearLayout.LayoutParams(-1,0,1));}
    private void home(){
        active=null;base();LinearLayout header=horizontal();header.addView(text("الرسائل",32,ink,true),new LinearLayout.LayoutParams(0,-2,1));header.addView(button("الإعدادات",this::settings,false));add(root,header,12);
        EditText field=new EditText(this);field.setSingleLine(true);field.setTextColor(ink);field.setHintTextColor(muted);field.setTextSize(16);field.setHint("البحث في الرسائل والأرقام");field.setBackground(shape(panel,26));field.setPadding(dp(18),dp(12),dp(18),dp(12));field.setText(query);add(root,field,10);
        field.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();renderHomeRows();}public void afterTextChanged(Editable e){}});
        filters=horizontal();add(root,filters,10);
        if(!Store.isDefault(this))add(root,button("تفعيل استقبال SMS — اختيار التطبيق الافتراضي",this::requestRole,false),10);
        scrollArea();add(root,button("رسائل الوسائط MMS — تجريبي",()->{if(Store.isDefault(this))startActivity(new Intent(this,MmsFeature.class));else requestRole();},false),8);add(root,button("عرض رسائل MMS المحفوظة",this::openSavedMms,false),8);add(root,button("+ رسالة SMS جديدة",()->compose("",""),true),0);renderHomeRows();root.setFocusableInTouchMode(true);root.requestFocus();
    }
    private void renderHomeRows(){
        if(rows==null||active!=null)return;
        filters.removeAllViews();String[] names={"الكل","غير مقروءة","المؤرشفة"};for(int n=0;n<3;n++){final int i=n;TextView b=button(names[i],()->{filter=i;renderHomeRows();},filter==i);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(2),0,dp(2),0);filters.addView(b,p);}
        Map<String,List<Store.Item>> groups=new LinkedHashMap<>();for(Store.Item m:all())groups.computeIfAbsent(key(m),k->new ArrayList<>()).add(m);
        List<String> keys=new ArrayList<>(groups.keySet());keys.sort((a,b)->{int p=Boolean.compare(flag("pin",b),flag("pin",a));return p!=0?p:Long.compare(groups.get(b).get(0).date,groups.get(a).get(0).date);});
        rows.removeAllViews();String q=query.trim().toLowerCase(Locale.ROOT);
        for(String k:keys){List<Store.Item> group=groups.get(k);Store.Item m=group.get(0);boolean archived=flag("archive",k);long unread=0;boolean match=q.isEmpty();for(Store.Item x:group){if(!x.read)unread++;if(title(x).toLowerCase(Locale.ROOT).contains(q)||(x.body!=null&&x.body.toLowerCase(Locale.ROOT).contains(q)))match=true;}
            if(!match||(filter==2?!archived:archived)||(filter==1&&unread==0))continue;
            LinearLayout row=horizontal();row.setPadding(dp(12),dp(13),dp(12),dp(13));row.setBackground(shape(panel,18));
            TextView avatar=text(m.local?"ت":"●",22,onAccent,true);avatar.setBackground(shape(accent,50));avatar.setGravity(Gravity.CENTER);row.addView(avatar,new LinearLayout.LayoutParams(dp(46),dp(46)));
            LinearLayout body=vertical();body.setPadding(dp(10),0,dp(8),0);body.addView(text((flag("pin",k)?"★ ":"")+title(m),17,ink,unread>0));TextView preview=text(m.body==null?"":m.body,14,muted,false);preview.setMaxLines(2);preview.setEllipsize(TextUtils.TruncateAt.END);body.addView(preview);body.addView(text(status(m),11,accent,false));row.addView(body,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout meta=vertical();meta.setGravity(Gravity.END);TextView date=text(time(m.date),10,muted,false);date.setMaxWidth(dp(84));meta.addView(date);if(unread>0){TextView count=text(Long.toString(unread),12,onAccent,true);count.setGravity(Gravity.CENTER);count.setPadding(dp(7),dp(3),dp(7),dp(3));count.setBackground(shape(accent,15));meta.addView(count);}row.addView(meta);
            add(rows,row,7);row.setOnClickListener(v->{active=k;markThread(k);renderThread();});row.setOnLongClickListener(v->{threadMenu(k);return true;});
        }
        if(rows.getChildCount()==0){TextView empty=text("لا توجد محادثات هنا",17,muted,false);empty.setGravity(Gravity.CENTER);empty.setPadding(0,dp(48),0,dp(48));add(rows,empty,0);}
    }

    private void openSavedMms(){
        if(!Store.isDefault(this)){requestRole();return;}
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<Long> ids=new ArrayList<>();
        try(android.database.Cursor cur=getContentResolver().query(android.net.Uri.parse("content://mms"),new String[]{"_id","date","sub","msg_box","m_type"},null,null,"date DESC")){
            if(cur!=null)while(cur.moveToNext()){
                long id=cur.getLong(0);int box=cur.getInt(3);int type=cur.getInt(4);
                String subject=cur.getString(2);String address=mmsAddress(id,box);
                String description=(box==1?"واردة":box==2?"مرسلة":box==3?"مسودة":"أخرى")+" • "+time(cur.getLong(1)*1000L);
                if(type==130)description+=" • لم تُنزّل الوسائط";
                labels.add(address+"\n"+(subject==null||subject.isEmpty()?"رسالة وسائط":subject)+"\n"+description);
                ids.add(id);
            }
        }catch(RuntimeException e){toast("تعذر قراءة رسائل MMS المحفوظة");return;}
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("رسائل MMS المحفوظة").setNegativeButton("إغلاق",null);
        if(ids.isEmpty())dialog.setMessage("لا توجد رسائل وسائط محفوظة. هذا العرض لا يدعم تنزيل أو إرسال MMS الجديدة بعد.");
        else dialog.setItems(labels.toArray(new String[0]),(d,n)->showSavedMms(ids.get(n)));
        dialog.show();
    }
    private String mmsAddress(long id,int box){
        try(android.database.Cursor q=getContentResolver().query(android.net.Uri.parse("content://mms/"+id+"/addr"),new String[]{"address","type"},null,null,null)){
            if(q!=null)while(q.moveToNext()){
                String a=q.getString(0);int t=q.getInt(1);
                if(t==(box==1?137:151)&&a!=null&&!a.equals("insert-address-token"))return a;
            }
        }catch(RuntimeException ignored){}
        return "مرسل / مستلم غير محدد";
    }
    private void showSavedMms(long id){
        LinearLayout parts=vertical();parts.setPadding(dp(16),dp(12),dp(16),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(parts);
        try(android.database.Cursor q=getContentResolver().query(android.net.Uri.parse("content://mms/part"),new String[]{"_id","ct","text"},"mid=?",new String[]{Long.toString(id)},null)){
            if(q!=null)while(q.moveToNext()){
                long pid=q.getLong(0);String mime=q.getString(1);String value=q.getString(2);
                if(mime==null)continue;
                android.net.Uri uri=android.net.Uri.parse("content://mms/part/"+pid);
                if("text/plain".equals(mime)){
                    if(value==null){try(java.io.InputStream in=getContentResolver().openInputStream(uri)){if(in!=null){byte[] b=new byte[65536];int n=in.read(b);if(n>0)value=new String(b,0,n,java.nio.charset.StandardCharsets.UTF_8);}}catch(java.io.IOException ignored){}}
                    if(value!=null)add(parts,text(value,16,ink,false),10);
                }else if(mime.startsWith("image/")){
                    android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;
                    try(java.io.InputStream in=getContentResolver().openInputStream(uri)){if(in!=null)android.graphics.BitmapFactory.decodeStream(in,null,opts);}catch(java.io.IOException ignored){}
                    opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1200&&opts.inSampleSize<1024)opts.inSampleSize*=2;
                    opts.inJustDecodeBounds=false;
                    try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
                        android.graphics.Bitmap bmp=in==null?null:android.graphics.BitmapFactory.decodeStream(in,null,opts);
                        if(bmp!=null){ImageView image=new ImageView(this);image.setImageBitmap(bmp);image.setAdjustViewBounds(true);image.setContentDescription("صورة مرفقة في MMS");add(parts,image,12);}
                        else add(parts,text("تعذر عرض الصورة",14,muted,false),8);
                    }catch(java.io.IOException|RuntimeException ignored){add(parts,text("تعذر عرض الصورة",14,muted,false),8);}
                }else if(!"application/smil".equals(mime)){add(parts,text("مرفق محفوظ: "+mime+" — المعاينة غير مدعومة",14,muted,false),8);}
            }
        }catch(RuntimeException e){add(parts,text("تعذر قراءة مرفقات الرسالة",14,muted,false),8);}
        if(parts.getChildCount()==0)add(parts,text("لا توجد وسائط قابلة للعرض أو لم تُنزّل بعد.",15,muted,false),8);
        new AlertDialog.Builder(this).setTitle("رسالة MMS محفوظة").setView(scroll).setNegativeButton("رجوع",(d,w)->openSavedMms()).setPositiveButton("إغلاق",null).show();
    }
    private void threadMenu(String k){String[] opts={flag("pin",k)?"إلغاء التثبيت":"تثبيت المحادثة",flag("archive",k)?"إلغاء الأرشفة":"أرشفة المحادثة","تحديد كمقروءة"};new AlertDialog.Builder(this).setItems(opts,(d,n)->{if(n==0)toggle("pin",k);if(n==1)toggle("archive",k);if(n==2)markThread(k);if(active==null)renderHomeRows();else renderThread();}).show();}
    private void markThread(String k){for(Store.Item m:thread(k)){if(!m.read){if(m.local){try(Store db=new Store(this)){db.mark(m.id);}}else if(Store.isDefault(this)){ContentValues v=new ContentValues();v.put("read",1);v.put("seen",1);try{getContentResolver().update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),v,null,null);}catch(SecurityException ignored){}}}getSystemService(NotificationManager.class).cancel(m.local?"local":"sms",(int)(m.id&0x7fffffff));}}
    private void renderThread(){
        if(active==null)return;String k=active;List<Store.Item> items=thread(k);if(items.isEmpty()){home();return;}Store.Item latest=items.get(0);
        base();LinearLayout header=horizontal();header.addView(button("رجوع",this::home,false));TextView name=text(title(latest),18,ink,true);name.setPadding(dp(10),0,dp(10),0);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));header.addView(button("⋮",()->threadMenu(k),false));add(root,header,12);add(root,text(latest.local?"رسائل محلية من التطبيق • ليست رسائل SMS":"محادثة الرسائل النصية SMS",12,muted,false),10);
        scrollArea();Collections.reverse(items);for(Store.Item m:items){LinearLayout wrap=horizontal();boolean sent=!m.local&&m.type!=Telephony.Sms.MESSAGE_TYPE_INBOX;wrap.setGravity(sent?Gravity.END:Gravity.START);LinearLayout bubble=vertical();bubble.setPadding(dp(14),dp(10),dp(14),dp(10));bubble.setBackground(shape(sent?soft:panel,18));TextView b=text(m.body==null?"":m.body,16,ink,false);b.setMaxWidth((int)(getResources().getDisplayMetrics().widthPixels*0.66));bubble.addView(b);bubble.addView(text(time(m.date)+" · "+status(m),10,muted,false));wrap.addView(bubble,new LinearLayout.LayoutParams(-2,-2));add(rows,wrap,8);bubble.setOnLongClickListener(v->{messageMenu(m);return true;});}
        if(!latest.local&&latest.address!=null&&latest.address.matches("[+]?[0-9]{3,20}"))add(root,button("كتابة رد",()->compose(latest.address,""),true),0);
        scroller.post(()->scroller.fullScroll(View.FOCUS_DOWN));
    }
    private void messageMenu(Store.Item m){new AlertDialog.Builder(this).setItems(new String[]{"نسخ النص"},(d,n)->{android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);cm.setPrimaryClip(ClipData.newPlainText("رسالة",m.body==null?"":m.body));toast("تم النسخ");}).show();}
    private void settings(){new AlertDialog.Builder(this).setTitle("الإعدادات").setItems(new String[]{"تطبيق الرسائل الافتراضي","السماح بالإشعارات","صوت وخصوصية الإشعارات","تجربة رسالة محلية","حول التطبيق"},(d,n)->{switch(n){case 0:requestRole();break;case 1:requestNotifications();break;case 2:startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));break;case 3:testLocal();break;default:new AlertDialog.Builder(this).setTitle("الرسائل — نسخة مطوّرة تجريبية").setMessage("رسائل SMS تحفظ في مخزن أندرويد. الرسائل المحلية تحفظ منفصلة وتتميز بوضوح. لا يوجد رفع للبيانات. يدعم معاينة MMS المحفوظة، وإرسال صور ونصوص MMS وتنزيلها يدويًا بصورة تجريبية في قسم مستقل. لا يدعم RCS. اختبر التطبيق قبل اعتماده.").setPositiveButton("إغلاق",null).show();}}).show();}
    private void requestRole(){RoleManager rm=getSystemService(RoleManager.class);if(rm==null||!rm.isRoleAvailable(RoleManager.ROLE_SMS)){toast("الجهاز لا يدعم الدور");return;}if(rm.isRoleHeld(RoleManager.ROLE_SMS)){toast("التطبيق افتراضي بالفعل");return;}new AlertDialog.Builder(this).setTitle("تفعيل SMS").setMessage("نسخة تجريبية؛ دعم MMS الجديد غير مختبر، ولا يدعم RCS. تستطيع العودة لتطبيق الرسائل السابق من إعدادات أندرويد.").setNegativeButton("إلغاء",null).setPositiveButton("متابعة",(d,w)->startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS),10)).show();}
    private void requestNotifications(){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},12);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==10&&Store.isDefault(this)){ArrayList<String> missing=new ArrayList<>();for(String p:new String[]{Manifest.permission.READ_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.RECEIVE_WAP_PUSH})if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),11);observe();}home();}
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grants){super.onRequestPermissionsResult(req,p,grants);observe();refreshLater();}
    private void observe(){if(!observing&&Store.isDefault(this)){try{getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI,true,observer);observing=true;}catch(SecurityException ignored){}}}
    @Override protected void onResume(){super.onResume();if(!registered){IntentFilter f=new IntentFilter("com.local.messages.REFRESH");if(Build.VERSION.SDK_INT>=33)registerReceiver(refresh,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(refresh,f,"com.local.messages.permission.DELIVER_LOCAL",null);registered=true;}observe();refreshLater();}
    @Override protected void onPause(){handler.removeCallbacks(refreshUi);if(registered){unregisterReceiver(refresh);registered=false;}if(observing){getContentResolver().unregisterContentObserver(observer);observing=false;}super.onPause();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleIntent(i);}
    private void handleIntent(Intent i){if(Intent.ACTION_SENDTO.equals(i.getAction())&&i.getData()!=null){String scheme=i.getData().getScheme();if("sms".equals(scheme)||"smsto".equals(scheme)){String a=i.getData().getSchemeSpecificPart();if(a!=null&&a.contains("?"))a=a.substring(0,a.indexOf('?'));compose(a,i.getStringExtra("sms_body"));}else toast("MMS غير مدعومة");}}
    private void compose(String address,String body){if(!Store.isDefault(this)){requestRole();return;}LinearLayout fields=vertical();fields.setPadding(dp(20),dp(8),dp(20),0);EditText phone=new EditText(this);phone.setHint("رقم المستلم");phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);phone.setText(address);fields.addView(phone);EditText message=new EditText(this);message.setHint("نص SMS");message.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);message.setMinLines(3);message.setText(body);fields.addView(message);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("رسالة جديدة").setMessage("الإرسال عبر الشريحة؛ قد تطبق رسوم. يدعم هذا الإصدار جزء SMS واحدًا.").setView(fields).setNegativeButton("إلغاء",null).setPositiveButton("إرسال",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{SendSms.send(this,phone.getText().toString().replace(" ",""),message.getText().toString());dialog.dismiss();refreshLater();toast("تم طلب الإرسال");}catch(RuntimeException e){toast(e.getMessage()==null?"تعذر الإرسال":e.getMessage());}}));dialog.show();}
    private void testLocal(){String body="رسالة اختبار محلية — ليست SMS حقيقية.";try(Store db=new Store(this)){long id=db.add(body);Notices.show(this,true,"التطبيق الأساسي (اختبار)",body,id);}filter=0;query="";home();}
    @Override public void onBackPressed(){if(active!=null)home();else super.onBackPressed();}
}
