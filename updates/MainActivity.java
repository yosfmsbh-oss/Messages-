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
    private boolean searchOpen=false;
    private boolean recipientScreen=false;
    private EditText recipientField;
    private LinearLayout recipientRows;
    private final ArrayList<String[]> recipientContacts=new ArrayList<>();
    private int recipientGeneration=0;
    private boolean composingNew=false;
    private boolean lastReady=false,lastDefault=false;
    private Runnable afterActivation;
    private Runnable voiceHook;
    private String pendingMediaRecipient;
    private boolean mediaSending;
    private final java.util.concurrent.ExecutorService io=java.util.concurrent.Executors.newSingleThreadExecutor();
    private int homeGen=0,threadGen=0,homeLimit=40,rippleRes=0;
    private List<Store.Item> cachedHome;
    private int homeScroll=0;
    private long namesCleared=0;
    private final Runnable searchRefresh=()->renderHomeRows();
    private String renderedThread=null;
    private EditText replyField;
    private final Map<String,String> drafts=new HashMap<>();
    private boolean darkMode=false;
    private boolean registered=false, observing=false;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refreshUi=()->{if(recipientScreen||composingNew)return;if(active==null)renderHomeRows();else if(active.equals(renderedThread))refreshThreadMessages(false);else renderThread();};
    private void refreshLater(){handler.removeCallbacks(refreshUi);handler.postDelayed(refreshUi,250);}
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
    // Names always sit on the right edge (RTL start), even when the name is Latin or a phone number.
    private void rightName(TextView t,String value){
        boolean number=value!=null&&value.replace(" ","").matches("[+]?[0-9]{3,20}");
        t.setTextDirection(number?View.TEXT_DIRECTION_LTR:View.TEXT_DIRECTION_FIRST_STRONG);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setGravity(Gravity.START|(t.getGravity()&Gravity.VERTICAL_GRAVITY_MASK));
    }
    private boolean flag(String name,String key){return prefs.getBoolean(name+":"+key,false);}
    private void toggle(String name,String key){prefs.edit().putBoolean(name+":"+key,!flag(name,key)).apply();}
    private TextView localThreadTitle;
    private String localSourceId(Store.Item m){
        if(notificationSource(m).isEmpty())return "";
        String line=m.body.substring(0,m.body.indexOf((char)10));
        return line.substring(line.lastIndexOf(" (")+2,line.length()-1);
    }
    private String key(Store.Item m){
        if(!m.local)return "sms:"+(m.address==null?"":m.address);
        String source=localSourceId(m);return source.isEmpty()?"local":"local:"+source;
    }
    private String notificationHeading(Store.Item m){
        String source=notificationSource(m);
        if(source.isEmpty())return "الرسائل المحلية";
        String content=displayBody(m).trim();
        int split=content.indexOf((char)10);
        if(split>0){String heading=content.substring(0,split).trim();if(!heading.isEmpty()&&heading.length()<=80)return heading;}
        return source;
    }
    private final Map<String,String> contactNames=new java.util.concurrent.ConcurrentHashMap<>();
    private String title(Store.Item m){
        if(m.local)return notificationHeading(m);
        String a=m.address;if(a==null||a.isEmpty())return "مرسل غير معروف";
        if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)return a;
        if(contactNames.containsKey(a))return contactNames.get(a);
        String result=a;
        if(a.replace(" ","").matches("[+]?[0-9]{3,20}")){
            android.net.Uri u=android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,android.net.Uri.encode(a));
            try(android.database.Cursor cursor=getContentResolver().query(u,new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME},null,null,null)){
                if(cursor!=null&&cursor.moveToFirst()&&cursor.getString(0)!=null)result=cursor.getString(0);
            }catch(RuntimeException ignored){}
        }
        contactNames.put(a,result);return result;
    }
    private void contactsPermission(){
        if(checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED){toast("عرض أسماء جهات الاتصال مفعّل");return;}
        new Ui.Dlg(this).setTitle("جهات الاتصال").setMessage("السماح اختياري، ويستخدم لعرض الأسماء المحفوظة على جهازك فقط.").setNegativeButton("إلغاء",null).setPositiveButton("متابعة",(d,w)->requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},15)).show();
    }
    private String time(long t){return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(t));}
    private String notificationSource(Store.Item m){
        if(!m.local||m.body==null||!m.body.startsWith("إشعار محلي من "))return "";
        int end=m.body.indexOf((char)10);if(end<0)return "";
        String line=m.body.substring(0,end);int pkg=line.lastIndexOf(" (");
        if(pkg<"إشعار محلي من ".length()||!line.endsWith(")"))return "";
        String name=line.substring("إشعار محلي من ".length(),pkg).trim();
        String id=line.substring(pkg+2,line.length()-1);
        return !name.isEmpty()&&id.matches("[A-Za-z0-9_]+([.][A-Za-z0-9_]+)+")?name:"";
    }
    private String displayBody(Store.Item m){
        String value=m.body==null?"":m.body;
        return notificationSource(m).isEmpty()?value:value.substring(value.indexOf((char)10)+1);
    }
    private String bodyWithoutRepeatedHeading(Store.Item m,String visibleHeading){
        String content=displayBody(m);
        if(!m.local||notificationSource(m).isEmpty()||visibleHeading==null)return content;
        int split=content.indexOf((char)10);
        if(split<=0)return content;
        if(!content.substring(0,split).trim().equals(visibleHeading.trim()))return content;
        String rest=content.substring(split+1);
        return rest.trim().isEmpty()?content:rest;
    }
    private String localCaption(Store.Item m){
        String source=notificationSource(m);return source.isEmpty()?"محلية":"محلية · "+source;
    }
    private String status(Store.Item m){if(m.local)return "رسالة محلية • ليست SMS";switch(m.type){case Telephony.Sms.MESSAGE_TYPE_SENT:return "SMS • "+SendSms.deliveryLabel(this,m.id);case Telephony.Sms.MESSAGE_TYPE_FAILED:return "SMS • تعذر الإرسال";case Telephony.Sms.MESSAGE_TYPE_OUTBOX:return "SMS • قيد الإرسال";case Telephony.Sms.MESSAGE_TYPE_DRAFT:return "SMS • مسودة";default:return "SMS • واردة";}}
    private List<Store.Item> all(){try(Store db=new Store(this)){return db.list(this,0);}}
    private List<Store.Item> thread(String k){try(Store db=new Store(this)){
        if(k.equals("local")||k.startsWith("local:")){
            List<Store.Item> items=db.list(this,2);List<Store.Item> selected=new ArrayList<>();
            for(Store.Item item:items)if(item.local&&key(item).equals(k))selected.add(item);return selected;
        }
        return db.thread(this,k);
    }}
    @Override public void onCreate(Bundle state){
        boolean dark=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        darkMode=dark;
        if(dark)setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        bg=color(dark?"#131316":"#FFFFFF");panel=color(dark?"#1F1F23":"#F0F4F9");ink=color(dark?"#E3E3E3":"#1F1F1F");muted=color(dark?"#C4C7C5":"#444746");accent=color(dark?"#A8C7FA":"#0B57D0");soft=color(dark?"#004A77":"#D3E3FD");onAccent=color(dark?"#062E6F":"#FFFFFF");
        prefs=getSharedPreferences("conversation_settings",MODE_PRIVATE);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        home();handleIntent(getIntent());
    }
    private void chrome(int c){root.setBackgroundColor(c);getWindow().setStatusBarColor(c);}
    private GradientDrawable topCard(int c){GradientDrawable d=shape(c,28);d.setCornerRadii(new float[]{dp(28),dp(28),dp(28),dp(28),0,0,0,0});return d;}
    private void base(){
        getWindow().setStatusBarColor(bg);
        root=vertical();root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setBackgroundColor(bg);root.setPadding(dp(16),dp(12),dp(16),dp(12));setContentView(root);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(dp(16)+a.left,dp(12)+a.top,dp(16)+a.right,dp(12)+a.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();}
    }
    private void scrollArea(){scroller=new ScrollView(this);scroller.setFillViewport(true);rows=vertical();scroller.addView(rows);root.addView(scroller,new LinearLayout.LayoutParams(-1,0,1));}
    private class Glyph extends View {
        private String kind;
        private int tint;
        private final android.graphics.Paint p=new android.graphics.Paint(3);
        Glyph(String k,int t){super(MainActivity.this);kind=k;tint=t;}
        void setGlyph(String k,int t){kind=k;tint=t;invalidate();}
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);canvas.save();float size=Math.min(getWidth(),getHeight());float scale=size/48f;if(!"message".equals(kind)&&!"voice".equals(kind)&&!"smsSend".equals(kind)&&!"person".equals(kind)&&!"bubble".equals(kind))scale*=0.90f;
            canvas.translate(getWidth()/2f-24*scale,getHeight()/2f-24*scale);canvas.scale(scale,scale);p.setTextAlign(android.graphics.Paint.Align.LEFT);
            p.setColor(tint);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth("bubble".equals(kind)?4f:2.8f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            if("search".equals(kind)){canvas.drawCircle(21,20,8,p);canvas.drawLine(27,26,35,34,p);}
            else if("menu".equals(kind)){p.setStyle(android.graphics.Paint.Style.FILL);for(int i=0;i<3;i++)canvas.drawCircle(24,15+i*9,2,p);}
            else if("back".equals(kind)){canvas.drawLine(10,24,36,24,p);canvas.drawLine(36,24,26,14,p);canvas.drawLine(36,24,26,34,p);}
            else if("voice".equals(kind)){float[] heights={5,12,22,14,6};for(int j=0;j<heights.length;j++)canvas.drawLine(12+j*6,24-heights[j]/2,12+j*6,24+heights[j]/2,p);}
            else if("emoji".equals(kind)){canvas.drawCircle(24,24,14,p);canvas.drawArc(16,17,32,33,20,140,false,p);p.setStyle(android.graphics.Paint.Style.FILL);canvas.drawCircle(19,20,1.8f,p);canvas.drawCircle(29,20,1.8f,p);}
            else if("smsSend".equals(kind)){android.graphics.Path path=new android.graphics.Path();path.moveTo(11,19);path.lineTo(35,8);path.lineTo(35,29);path.close();canvas.drawPath(path,p);canvas.drawLine(11,19,34,19,p);p.setStyle(android.graphics.Paint.Style.FILL);p.setTextAlign(android.graphics.Paint.Align.CENTER);p.setTextSize(8);canvas.drawText("SMS",24,39,p);}
            else if("send".equals(kind)){android.graphics.Path path=new android.graphics.Path();path.moveTo(36,24);path.lineTo(12,12);path.lineTo(17,24);path.lineTo(12,36);path.close();canvas.drawPath(path,p);canvas.drawLine(17,24,36,24,p);}
            else if("plus".equals(kind)||"plusdot".equals(kind)){canvas.drawCircle(24,24,15,p);canvas.drawLine(24,15,24,33,p);canvas.drawLine(15,24,33,24,p);if("plusdot".equals(kind)){p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xFF7CACF8);canvas.drawCircle(13,11,4.2f,p);}}
            else if("phone".equals(kind)){android.graphics.Path path=new android.graphics.Path();path.moveTo(13,11);path.lineTo(20,11);path.lineTo(23,19);path.lineTo(19,23);path.quadTo(22,29,28,31);path.lineTo(32,27);path.lineTo(39,30);path.lineTo(39,37);path.quadTo(18,42,11,20);path.quadTo(10,14,13,11);path.close();p.setStyle(android.graphics.Paint.Style.FILL);canvas.drawPath(path,p);}
            else if("close".equals(kind)){canvas.drawLine(13,13,35,35,p);canvas.drawLine(35,13,13,35,p);}
            else if("archive".equals(kind)){canvas.drawRoundRect(9,9,39,39,3,3,p);canvas.drawLine(9,17,39,17,p);canvas.drawLine(24,22,24,33,p);canvas.drawLine(19,28,24,33,p);canvas.drawLine(29,28,24,33,p);}
            else if("block".equals(kind)){canvas.drawCircle(24,24,15,p);canvas.drawLine(13,13,35,35,p);}
            else if("check".equals(kind)){canvas.drawLine(9,25,19,35,p);canvas.drawLine(19,35,39,14,p);}
            else if("clock".equals(kind)){canvas.drawCircle(24,24,15,p);canvas.drawLine(24,14,24,24,p);canvas.drawLine(24,24,31,29,p);}
            else if("gear".equals(kind)){canvas.drawCircle(24,24,11,p);canvas.drawCircle(24,24,4,p);for(int j=0;j<8;j++){double r=j*Math.PI/4;canvas.drawLine(24+(float)Math.cos(r)*11,24+(float)Math.sin(r)*11,24+(float)Math.cos(r)*16,24+(float)Math.sin(r)*16,p);}}
            else if("star".equals(kind)){android.graphics.Path path=new android.graphics.Path();for(int j=0;j<10;j++){double r=-Math.PI/2+j*Math.PI/5;float len=j%2==0?17:7.5f,x=24+(float)Math.cos(r)*len,y=25+(float)Math.sin(r)*len;if(j==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();canvas.drawPath(path,p);}
            else if("text".equals(kind)){canvas.drawLine(11,12,37,12,p);canvas.drawLine(24,12,24,37,p);}
            else if("image".equals(kind)){canvas.drawRoundRect(11,11,37,37,4,4,p);canvas.drawCircle(19,19,3,p);canvas.drawLine(12,31,23,23,p);canvas.drawLine(23,23,36,34,p);}
            else if("message".equals(kind)){android.graphics.Path path=new android.graphics.Path();path.moveTo(20,12);path.lineTo(30,12);path.quadTo(39,12,39,22);path.quadTo(39,31,30,31);path.lineTo(23,31);path.lineTo(23,39);path.lineTo(12,28);path.quadTo(6,21,13,15);path.quadTo(16,12,20,12);path.close();canvas.drawPath(path,p);}
            else if("bubble".equals(kind)){android.graphics.Path path=new android.graphics.Path();path.moveTo(19,10);path.lineTo(29,10);path.arcTo(new android.graphics.RectF(20,10,38,28),-90,180);path.lineTo(22,28);path.lineTo(22,35);path.lineTo(16,28.4f);path.cubicTo(7,26,7,12,19,10);path.close();canvas.drawPath(path,p);}
            else if("mic".equals(kind)){p.setStyle(android.graphics.Paint.Style.FILL);canvas.drawRoundRect(18,7,30,27,6,6,p);p.setStyle(android.graphics.Paint.Style.STROKE);canvas.drawArc(11,13,37,35,0,180,false,p);canvas.drawLine(24,35,24,42,p);}
            else {p.setStyle(android.graphics.Paint.Style.FILL);canvas.drawCircle(24,17,7,p);canvas.drawRoundRect(12,25,36,38,9,9,p);}
            canvas.restore();
        }
    }
    private View iconButton(String kind,String description,Runnable action){
        Glyph v=new Glyph(kind,ink);v.setContentDescription(description);v.setFocusable(true);v.setClickable(true);v.setOnClickListener(x->action.run());return v;
    }
    private void homeMenu(View anchor){
        final Dialog sheet=new Dialog(this,darkMode?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        int back=color(darkMode?"#29292D":"#E9EEF6");
        LinearLayout page=vertical();page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);page.setBackgroundColor(back);page.setFitsSystemWindows(true);
        LinearLayout header=horizontal();header.setPadding(dp(16),dp(8),dp(12),dp(8));header.setBackgroundColor(color(darkMode?"#343438":"#DDE3EC"));
        Glyph avatar=new Glyph("person",onAccent);avatar.setBackground(shape(accent,50));header.addView(avatar,new LinearLayout.LayoutParams(dp(30),dp(30)));
        TextView name=text("الرسائل",17,ink,false);name.setPadding(dp(12),0,0,0);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(iconButton("close","إغلاق",sheet::dismiss),new LinearLayout.LayoutParams(dp(48),dp(48)));page.addView(header);
        LinearLayout list=vertical();list.setPadding(dp(16),dp(4),dp(16),dp(24));
        menuGroup(list,sheet,new String[][]{{"message","جميع المحادثات"},{"message","غير المقروءة"},{"archive","الرسائل المؤرشفة"},{"block","الرسائل المحظورة"},{"star","الرسائل المميزة بنجمة"},{"check","وضع علامة \"مقروءة\" على كل الرسائل"}},new Runnable[]{()->{filter=0;home();},()->{filter=1;home();},()->{filter=2;home();},()->{filter=3;home();},this::showStarred,this::markAllRead});
        menuGroup(list,sheet,new String[][]{{"image","رسائل الوسائط MMS"},{"image","رسائل MMS المحفوظة"},{"clock","الرسائل المجدولة"}},new Runnable[]{()->{if(Store.isDefault(this))startActivity(new Intent(this,MmsFeature.class));else requestRole();},this::openSavedMms,()->Extras.scheduledList(this)});
        menuGroup(list,sheet,new String[][]{{"text","حجم خط المحادثة"},{"gear","إعدادات الرسائل"}},new Runnable[]{this::chooseTextSize,this::settings});
        ScrollView scroll=new ScrollView(this);scroll.addView(list);page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        sheet.setContentView(page);sheet.getWindow().setStatusBarColor(back);sheet.getWindow().setNavigationBarColor(back);
        if(!darkMode)sheet.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        sheet.show();
    }
    private void menuGroup(LinearLayout list,Dialog sheet,String[][] items,Runnable[] actions){
        for(int i=0;i<items.length;i++){
            final Runnable action=actions[i];LinearLayout row=horizontal();row.setPadding(dp(16),dp(8),dp(16),dp(8));row.setMinimumHeight(dp(58));
            GradientDrawable d=shape(color(darkMode?"#18181B":"#FFFFFF"),4);float top=dp(i==0?28:4),end=dp(i==items.length-1?28:4);d.setCornerRadii(new float[]{top,top,top,top,end,end,end,end});row.setBackground(d);
            row.addView(new Glyph(items[i][0],muted),new LinearLayout.LayoutParams(dp(26),dp(26)));
            TextView label=text(items[i][1],15,ink,false);label.setPadding(dp(14),0,0,0);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->{sheet.dismiss();action.run();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(i==0?14:2);list.addView(row,lp);
        }
    }
    private void markAllRead(){
        Set<String> keys=new LinkedHashSet<>();for(Store.Item m:all())if(!m.read)keys.add(key(m));
        for(String k:keys)markThread(k);home();
    }
    private void newMessage(){
        if(!Store.isDefault(this)||!smsReady()){afterActivation=this::newMessage;requestRole();return;}
        openRecipients("");
    }
    private String cleanRecipient(String value){
        if(value==null)return "";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<value.length();i++){char ch=value.charAt(i);int n=Character.digit(ch,10);if(n>=0)out.append(n);else if(ch=='+'&&out.length()==0)out.append(ch);else if(!Character.isWhitespace(ch)&&ch!='-'&&ch!='('&&ch!=')')return "";}
        return out.toString();
    }
    private String selectedSimLabel(){
        int id=prefs.getInt("sms_sim",-1);
        if(id<0)id=android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId();
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED)try{
            android.telephony.SubscriptionInfo info=getSystemService(android.telephony.SubscriptionManager.class).getActiveSubscriptionInfo(id);
            if(info!=null)return "SIM "+(info.getSimSlotIndex()+1)+" · "+info.getDisplayName();
        }catch(RuntimeException ignored){}
        return "الشريحة الافتراضية";
    }
    private void openRecipients(String initial){
        recipientScreen=true;composingNew=false;active=null;renderedThread=null;base();chrome(color(darkMode?"#1F1F23":"#FFFFFF"));
        LinearLayout header=horizontal();header.addView(iconButton("back","رجوع",this::home),new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=text("محادثة جديدة",23,ink,false);header.addView(title,new LinearLayout.LayoutParams(0,dp(52),1));title.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);add(root,header,14);
        LinearLayout form=vertical();form.setPadding(dp(16),dp(10),dp(16),dp(12));form.setBackground(shape(color(darkMode?"#29292D":"#F0F4F9"),28));
        LinearLayout to=horizontal();to.addView(text("إلى:",16,ink,false));recipientField=new EditText(this);recipientField.setSingleLine(true);recipientField.setTextColor(ink);recipientField.setHintTextColor(muted);recipientField.setTextSize(15);recipientField.setBackgroundColor(Color.TRANSPARENT);recipientField.setHint("يمكنك البحث بالاسم أو رقم الهاتف");recipientField.setText(initial);recipientField.setPadding(dp(10),dp(12),dp(10),dp(12));to.addView(recipientField,new LinearLayout.LayoutParams(0,-2,1));form.addView(to);
        LinearLayout via=horizontal();via.addView(text("عبر:",14,muted,false));TextView sim=button(selectedSimLabel(),()->Extras.simPicker(this),false);GradientDrawable outline=shape(Color.TRANSPARENT,8);outline.setStroke(dp(1),color(darkMode?"#47474D":"#C4C7C5"));sim.setBackground(outline);sim.setTextColor(ink);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-2,-2);sp.setMarginStart(dp(10));via.addView(sim,sp);form.addView(via);add(root,form,16);
        if(checkSelfPermission(Manifest.permission.READ_CONTACTS)!=PackageManager.PERMISSION_GRANTED)add(root,button("عرض جهات الاتصال — السماح اختياري",()->requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},17),false),12);
        ScrollView scroll=new ScrollView(this);recipientRows=vertical();scroll.addView(recipientRows);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        recipientField.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){renderRecipients();}public void afterTextChanged(Editable e){}});
        recipientField.setOnEditorActionListener((v,id,event)->{String n=cleanRecipient(recipientField.getText().toString());if(n.matches("[+]?[0-9]{3,20}")){chooseRecipient(n,n);return true;}return false;});
        recipientContacts.clear();renderRecipients();root.setFocusableInTouchMode(true);root.requestFocus();
        final int generation=++recipientGeneration;
        if(checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED)new Thread(()->{
            ArrayList<String[]> contacts=new ArrayList<>();HashSet<String> seen=new HashSet<>();
            try(android.database.Cursor q=getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,new String[]{"display_name","data1"},null,null,"display_name COLLATE LOCALIZED ASC")){
                if(q!=null)while(q.moveToNext()){String name=q.getString(0),num=cleanRecipient(q.getString(1));if(!num.matches("[+]?[0-9]{3,20}")||!seen.add(num))continue;contacts.add(new String[]{name==null||name.trim().isEmpty()?num:name,num});}
            }catch(RuntimeException ignored){}
            runOnUiThread(()->{if(recipientScreen&&generation==recipientGeneration&&!isFinishing()){recipientContacts.clear();recipientContacts.addAll(contacts);renderRecipients();}});
        }).start();
    }
    private void renderRecipients(){
        if(!recipientScreen||recipientRows==null||recipientField==null)return;
        recipientRows.removeAllViews();String q=recipientField.getText().toString().trim().toLowerCase(Locale.ROOT),num=cleanRecipient(q);
        if(num.matches("[+]?[0-9]{3,20}"))addRecipientRow("إرسال إلى "+num,num,()->chooseRecipient(num,num));
        int shown=0;for(String[] person:recipientContacts){
            if(!q.isEmpty()&&!person[0].toLowerCase(Locale.ROOT).contains(q)&&!(num.length()>0&&person[1].contains(num)))continue;
            addRecipientRow(person[0],person[1],()->chooseRecipient(person[0],person[1]));if(++shown>=120)break;
        }
        if(shown==0&&recipientRows.getChildCount()==0){TextView hint=text("اكتب رقم الهاتف أو اختر جهة اتصال",15,muted,false);hint.setGravity(Gravity.CENTER);hint.setPadding(0,dp(24),0,dp(24));add(recipientRows,hint,0);}
    }
    private void addRecipientRow(String name,String number,Runnable choose){
        LinearLayout row=horizontal();row.setPadding(dp(16),dp(14),dp(16),dp(14));row.setBackground(shape(color(darkMode?"#29292D":"#F0F4F9"),14));row.setMinimumHeight(dp(76));
        int[] palette={0xFFFBC934,0xFFED675C,0xFF5BB974,0xFFAF5CF7};
        TextView avatar=text(name.isEmpty()?"#":name.substring(0,1),24,color("#29292D"),false);avatar.setGravity(Gravity.CENTER);avatar.setBackground(shape(palette[Math.floorMod(name.hashCode(),palette.length)],50));row.addView(avatar,new LinearLayout.LayoutParams(dp(46),dp(46)));
        LinearLayout info=vertical();info.setPadding(dp(12),0,0,0);TextView label=text(name,17,ink,false);label.setMaxLines(1);label.setEllipsize(TextUtils.TruncateAt.END);rightName(label,name);info.addView(label,new LinearLayout.LayoutParams(-1,-2));TextView phone=text(number,14,muted,false);phone.setTextDirection(View.TEXT_DIRECTION_LTR);phone.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);info.addView(phone,new LinearLayout.LayoutParams(-1,-2));row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        row.setClickable(true);row.setFocusable(true);row.setOnClickListener(v->choose.run());add(recipientRows,row,3);
    }
    private void chooseRecipient(String name,String number){
        recipientScreen=false;recipientGeneration++;
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(recipientField.getWindowToken(),0);
        String key="sms:"+number;List<Store.Item> existing=thread(key);
        if(!existing.isEmpty()){composingNew=false;active=key;markThread(key);renderThread();return;}
        composingNew=true;active=null;voiceHook=null;base();
        LinearLayout header=horizontal();header.addView(iconButton("back","رجوع",()->openRecipients(number)),new LinearLayout.LayoutParams(dp(46),dp(48)));TextView who=text(name,20,ink,false);rightName(who,name);header.addView(who,new LinearLayout.LayoutParams(0,-2,1));header.addView(iconButton("phone","اتصال",()->dial(number)),new LinearLayout.LayoutParams(dp(46),dp(48)));add(root,header,8);
        TextView empty=text("بداية محادثة جديدة",14,muted,false);empty.setGravity(Gravity.CENTER);empty.setBackground(shape(panel,26));root.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        add(root,makeComposer(key,number,()->{composingNew=false;active=key;renderThread();}),0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
    private String shortTime(long value){
        long minutes=Math.max(0,(System.currentTimeMillis()-value)/60000);
        if(minutes==0)return "الآن";
        if(minutes<60)return String.format(new Locale("ar"),"%d دقيقة",minutes);
        Calendar now=Calendar.getInstance(),then=Calendar.getInstance();then.setTimeInMillis(value);
        if(now.get(Calendar.YEAR)==then.get(Calendar.YEAR)&&now.get(Calendar.DAY_OF_YEAR)==then.get(Calendar.DAY_OF_YEAR))return DateFormat.getTimeInstance(DateFormat.SHORT,new Locale("ar")).format(new Date(value));
        now.add(Calendar.DAY_OF_YEAR,-1);
        if(now.get(Calendar.YEAR)==then.get(Calendar.YEAR)&&now.get(Calendar.DAY_OF_YEAR)==then.get(Calendar.DAY_OF_YEAR))return "أمس";
        if(minutes<7*1440)return new java.text.SimpleDateFormat("EEEE",new Locale("ar")).format(new Date(value));
        return new java.text.SimpleDateFormat("d MMM",new Locale("ar")).format(new Date(value));
    }
    private void home(){
        recipientScreen=false;composingNew=false;recipientGeneration++;active=null;renderedThread=null;replyField=null;voiceHook=null;lastDefault=Store.isDefault(this);lastReady=smsReady();base();
        // Full-width list with a restrained top bar and a floating compose action.
        root.setPadding(0,0,0,0);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);return WindowInsets.CONSUMED;});root.requestApplyInsets();}
        chrome(color(darkMode?"#29292D":"#E9EEF6"));
        LinearLayout header=horizontal();header.setPadding(dp(20),dp(6),dp(16),dp(10));
        TextView heading=text(filter==4?"المميزة بنجمة":filter==3?"المحظورة":filter==2?"المؤرشفة":filter==1?"غير المقروءة":"الرسائل",24,ink,false);heading.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        header.addView(heading,new LinearLayout.LayoutParams(0,dp(52),1));
        header.addView(iconButton(searchOpen?"back":"search",searchOpen?"إغلاق البحث":"البحث",()->{searchOpen=!searchOpen;if(!searchOpen)query="";home();}),new LinearLayout.LayoutParams(dp(48),dp(48)));
        Glyph menu=new Glyph("person",onAccent);menu.setBackground(shape(accent,50));menu.setContentDescription("المزيد من الخيارات");menu.setClickable(true);menu.setFocusable(true);menu.setOnClickListener(v->homeMenu(v));LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(34),dp(34));mp.setMarginStart(dp(12));header.addView(menu,mp);
        add(root,header,0);
        if(searchOpen){
            EditText field=new EditText(this);field.setSingleLine(true);field.setTextColor(ink);field.setHintTextColor(muted);field.setTextSize(16);field.setHint("البحث في الرسائل والأرقام");field.setBackground(shape(panel,24));field.setPadding(dp(18),dp(12),dp(18),dp(12));field.setText(query);
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.setMargins(dp(12),0,dp(12),dp(8));root.addView(field,fp);
            field.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();handler.removeCallbacks(searchRefresh);handler.postDelayed(searchRefresh,180);}public void afterTextChanged(Editable e){}});
            field.requestFocus();field.setSelection(field.length());field.post(()->((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
        }
        if(!Store.isDefault(this)||!smsReady()){TextView setup=button(Store.isDefault(this)?"السماح بصلاحيات الرسائل":"تفعيل استقبال SMS",this::requestRole,false);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.setMargins(dp(14),0,dp(14),dp(8));root.addView(setup,sp);}
        FrameLayout content=new FrameLayout(this);content.setBackground(topCard(color(darkMode?"#1F1F23":"#FFFFFF")));content.setClipToOutline(true);
        scroller=new ScrollView(this);scroller.setFillViewport(true);scroller.setVerticalScrollBarEnabled(false);rows=vertical();rows.setPadding(0,dp(8),0,dp(96));scroller.addView(rows,new ScrollView.LayoutParams(-1,-2));content.addView(scroller,new FrameLayout.LayoutParams(-1,-1));
        Glyph fab=new Glyph("bubble",color(darkMode?"#D9E2FF":"#2A56A8"));fab.setContentDescription("إنشاء رسالة جديدة");fab.setBackground(shape(color(darkMode?"#254CA0":"#D6E3FD"),50));fab.setElevation(dp(6));fab.setClickable(true);fab.setFocusable(true);fab.setOnClickListener(v->newMessage());FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(58),dp(58),Gravity.BOTTOM|Gravity.LEFT);p.setMargins(dp(18),0,0,dp(22));content.addView(fab,p);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        if(cachedHome!=null){buildHomeRows(cachedHome);final ScrollView homeView=scroller;homeView.post(()->homeView.scrollTo(0,homeScroll));}renderHomeRows();if(!searchOpen){root.setFocusableInTouchMode(true);root.requestFocus();}
    }
    private void renderHomeRows(){
        if(rows==null||active!=null)return;
        final int gen=++homeGen;
        io.execute(()->{
            List<Store.Item> loaded;try{loaded=all();}catch(RuntimeException e){return;}
            final List<Store.Item> data=loaded;
            HashSet<String> seenKeys=new HashSet<>();for(Store.Item m:data)if(seenKeys.add(key(m)))title(m);
            runOnUiThread(()->{if(gen==homeGen&&!isFinishing()&&rows!=null&&active==null&&!recipientScreen&&!composingNew){int position=scroller.getScrollY();cachedHome=data;buildHomeRows(data);final ScrollView homeView=scroller;homeView.post(()->{if(homeView==scroller)homeView.scrollTo(0,position);});}});
        });
    }
    private void buildHomeRows(List<Store.Item> data){
        Map<String,List<Store.Item>> groups=new LinkedHashMap<>();for(Store.Item m:data)groups.computeIfAbsent(key(m),k->new ArrayList<>()).add(m);
        List<String> keys=new ArrayList<>(groups.keySet());keys.sort((a,b)->{int p=Boolean.compare(flag("pin",b),flag("pin",a));return p!=0?p:Long.compare(groups.get(b).get(0).date,groups.get(a).get(0).date);});
        rows.removeAllViews();String q=query.trim().toLowerCase(Locale.ROOT);
        int shownRows=0;boolean hasMore=false;
        for(String k:keys){List<Store.Item> group=groups.get(k);Store.Item m=group.get(0);boolean archived=flag("archive",k);long unread=0;boolean match=q.isEmpty();for(Store.Item x:group){if(!x.read)unread++;if(!match&&(title(x).toLowerCase(Locale.ROOT).contains(q)||(x.address!=null&&x.address.toLowerCase(Locale.ROOT).contains(q))||(x.body!=null&&x.body.toLowerCase(Locale.ROOT).contains(q))))match=true;}
            boolean blocked=!m.local&&Extras.blocked(this,m.address);if(!match||(filter==3?!blocked:blocked)||(filter!=3&&filter!=4&&(filter==2?!archived:archived))||(filter==1&&unread==0)||(filter==4&&!group.stream().anyMatch(this::isStarred)))continue;
            if(shownRows>=homeLimit){hasMore=true;break;}shownRows++;
            LinearLayout row=horizontal();row.setPadding(dp(16),dp(11),dp(16),dp(11));row.setMinimumHeight(dp(82));
            if(rippleRes==0){android.util.TypedValue ripple=new android.util.TypedValue();if(getTheme().resolveAttribute(android.R.attr.selectableItemBackground,ripple,true))rippleRes=ripple.resourceId;}if(rippleRes!=0)row.setBackgroundResource(rippleRes);
            String display=title(m);
            View avatar;
            if(m.local){
                Glyph person=new Glyph("person",darkMode?color("#AAB0BA"):color("#AEB3B8"));
                person.setBackground(shape(darkMode?color("#32353B"):color("#EDEEF1"),50));
                person.setContentDescription("إشعار محلي وليس SMS");avatar=person;
            }
            else if(m.address!=null&&!display.equals(m.address)&&!display.isEmpty()){int[] palette={0xFFF69DA0,0xFFFFBB4F,0xFFACB4FF,0xFF6FCF97,0xFF78C5E8};TextView initial=text(display.substring(0,1),28,Color.WHITE,false);initial.setGravity(Gravity.CENTER);initial.setBackground(shape(palette[Math.floorMod(display.hashCode(),palette.length)],50));avatar=initial;}
            else {Glyph person=new Glyph("person",darkMode?color("#AAB0BA"):color("#AEB3B8"));person.setBackground(shape(darkMode?color("#32353B"):color("#EDEEF1"),50));avatar=person;}
            row.addView(avatar,new LinearLayout.LayoutParams(dp(54),dp(54)));
            LinearLayout body=vertical();body.setGravity(Gravity.CENTER_VERTICAL);body.setPadding(dp(14),0,dp(8),0);
            TextView sender=text((flag("pin",k)?"★ ":"")+display,17,ink,unread>0);sender.setMaxLines(1);sender.setEllipsize(TextUtils.TruncateAt.END);rightName(sender,display);body.addView(sender,new LinearLayout.LayoutParams(-1,-2));
            TextView preview=text(bodyWithoutRepeatedHeading(m,display),15,unread>0?ink:muted,unread>0);preview.setMaxLines(1);preview.setEllipsize(TextUtils.TruncateAt.END);preview.setPadding(0,dp(5),0,0);body.addView(preview);
            row.addView(body,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout meta=vertical();meta.setGravity(Gravity.END);TextView date=text(shortTime(m.date),11,muted,false);date.setGravity(Gravity.END);date.setMaxWidth(dp(72));meta.addView(date);
            if(unread>0){View dot=new View(this);dot.setBackground(shape(accent,12));dot.setContentDescription(unread+" رسائل غير مقروءة");LinearLayout.LayoutParams dotP=new LinearLayout.LayoutParams(dp(8),dp(8));dotP.topMargin=dp(7);meta.addView(dot,dotP);}LinearLayout.LayoutParams mt=new LinearLayout.LayoutParams(-2,-2);mt.gravity=Gravity.TOP;mt.topMargin=dp(4);row.addView(meta,mt);
            add(rows,row,0);row.setOnClickListener(v->{homeScroll=scroller.getScrollY();active=k;renderThread();io.execute(()->markThread(k));});row.setOnLongClickListener(v->{threadMenu(k);return true;});
        }
        if(hasMore){TextView moreBtn=button("عرض المزيد",()->{homeLimit+=40;buildHomeRows(data);},false);LinearLayout.LayoutParams moreLp=new LinearLayout.LayoutParams(-1,-2);moreLp.setMargins(dp(14),dp(8),dp(14),dp(8));rows.addView(moreBtn,moreLp);}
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
        AlertDialog.Builder dialog=new Ui.Dlg(this).setTitle("رسائل MMS المحفوظة").setNegativeButton("إغلاق",null);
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
        new Ui.Dlg(this).setTitle("رسالة MMS محفوظة").setView(scroll).setNegativeButton("رجوع",(d,w)->openSavedMms()).setPositiveButton("إغلاق",null).show();
    }
    private void threadMenu(String k){
        List<Store.Item> messages=thread(k);if(messages.isEmpty())return;Store.Item first=messages.get(0);
        ArrayList<String> opts=new ArrayList<>(Arrays.asList(flag("pin",k)?"إلغاء التثبيت":"تثبيت المحادثة",flag("archive",k)?"إلغاء الأرشفة":"أرشفة المحادثة","تحديد كمقروءة"));
        if(!first.local){opts.add("تحديد كغير مقروءة");opts.add("حذف محادثة SMS");opts.add(Extras.blocked(this,first.address)?"إلغاء حظر المرسل":"حظر المرسل");}
        new Ui.Dlg(this).setItems(opts.toArray(new String[0]),(d,n)->{
            if(n==0)toggle("pin",k);else if(n==1){toggle("archive",k);if(active!=null){home();return;}}
            else if(n==2)markThread(k);else if(n==3){markUnread(first);if(active!=null){home();return;}}
            else if(n==4){confirmDelete(messages,true);return;}else if(n==5){boolean blocked=Extras.blocked(this,first.address);new Ui.Dlg(this).setTitle(blocked?"إلغاء الحظر":"حظر المرسل").setMessage("رسائل المرسل المحظور تبقى محفوظة وتظهر في قسم المحظورة دون إشعار SMS جديد.").setNegativeButton("إلغاء",null).setPositiveButton("تأكيد",(x,w)->{Extras.block(this,first.address,!blocked);home();}).show();return;}
            if(active==null)renderHomeRows();else refreshThreadMessages(false);
        }).show();
    }
    private void markUnread(Store.Item m){
        if(m.local||!Store.isDefault(this))return;
        ContentValues values=new ContentValues();values.put("read",0);values.put("seen",1);
        try{getContentResolver().update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),values,null,null);}catch(RuntimeException e){toast("تعذر تحديث الرسالة");}
    }
    private void confirmDelete(List<Store.Item> messages,boolean whole){
        if(!Store.isDefault(this)){requestRole();return;}
        ArrayList<Long> ids=new ArrayList<>();for(Store.Item m:messages)if(!m.local)ids.add(m.id);
        if(ids.isEmpty())return;
        new Ui.Dlg(this).setTitle(whole?"حذف المحادثة؟":"حذف الرسالة؟").setMessage("سيتم حذف "+ids.size()+" من رسائل SMS نهائيًا من مخزن الرسائل في الجهاز، وليس من هذه الواجهة فقط.").setNegativeButton("إلغاء",null).setPositiveButton("حذف",(d,w)->{
            int deleted=0;for(long id:ids)try{deleted+=getContentResolver().delete(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,id),null,null);}catch(RuntimeException ignored){}
            toast("تم حذف "+deleted+" رسالة");if(whole)home();else refreshLater();
        }).show();
    }
    private void markThread(String k){for(Store.Item m:thread(k)){if(!m.read){if(m.local){try(Store db=new Store(this)){db.mark(m.id);}}else if(Store.isDefault(this)){ContentValues v=new ContentValues();v.put("read",1);v.put("seen",1);try{getContentResolver().update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI,m.id),v,null,null);}catch(SecurityException ignored){}}getSystemService(NotificationManager.class).cancel(m.local?"local":"sms",(int)(m.id&0x7fffffff));}}}
    private boolean canReply(Store.Item m){
        return !m.local&&m.address!=null&&m.address.replace(" ","").matches("[+]?[0-9]{3,20}");
    }
    private void dial(String address){
        try{startActivity(new Intent(Intent.ACTION_DIAL,android.net.Uri.fromParts("tel",address,null)));}catch(ActivityNotFoundException e){toast("لا يوجد تطبيق اتصال");}
    }
    private void mediaMenu(){
        new Ui.Dlg(this).setTitle("إرفاق وسائط").setItems(new String[]{"إرسال صورة عبر MMS (تجريبي)"},(d,n)->{if(Store.isDefault(this))startActivity(new Intent(this,MmsFeature.class).putExtra("recipient",active!=null&&active.startsWith("sms:")?active.substring(4):""));else requestRole();}).setNegativeButton("إلغاء",null).show();
    }
    private void openMediaComposer(String recipient,String mode){
        if(!Store.isDefault(this)||!smsReady()){afterActivation=()->openMediaComposer(recipient,mode);requestRole();return;}
        pendingMediaRecipient=recipient;
        Intent picker;
        if("record".equals(mode))picker=new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION);
        else if("audio".equals(mode))picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE);
        else picker=new Intent("android.provider.action.PICK_IMAGES").setType("image/*");
        try{startActivityForResult(picker,81);}catch(ActivityNotFoundException e){
            if("image".equals(mode))try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),81);}catch(ActivityNotFoundException ex){toast("لا يوجد منتقي صور");}
            else toast("لا يوجد تطبيق مناسب");
        }
    }
    private String carrierLabel(){
        int id=prefs.getInt("sms_sim",-1);
        if(id<0)id=android.telephony.SubscriptionManager.getDefaultSmsSubscriptionId();
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED)try{
            android.telephony.SubscriptionInfo info=getSystemService(android.telephony.SubscriptionManager.class).getActiveSubscriptionInfo(id);
            if(info!=null&&info.getDisplayName()!=null)return info.getDisplayName().toString();
        }catch(RuntimeException ignored){}
        return "SMS";
    }
    private void pickEmoji(EditText input){
        String[] emoji={"😀","😊","😂","❤️","👍","🙏","🌹","🎉","😅","🤔","✅","✨","😎","😢","👏","🤍"};
        GridLayout grid=new GridLayout(this);grid.setColumnCount(4);grid.setPadding(dp(10),dp(10),dp(10),dp(10));AlertDialog dialog=new Ui.Dlg(this).setTitle("الرموز التعبيرية").setView(grid).setNegativeButton("إغلاق",null).create();
        for(String value:emoji){TextView cell=text(value,27,ink,false);cell.setGravity(Gravity.CENTER);grid.addView(cell,new android.view.ViewGroup.LayoutParams(dp(56),dp(56)));cell.setOnClickListener(v->{int pos=Math.max(0,input.getSelectionStart()),end=Math.max(pos,input.getSelectionEnd());input.getText().replace(pos,end,value);dialog.dismiss();input.requestFocus();});}dialog.show();
    }
    private LinearLayout makeComposer(String key,String recipient,Runnable afterSend){
        LinearLayout bar=horizontal();bar.setBackgroundColor(Color.TRANSPARENT);bar.setClipChildren(false);bar.setClipToPadding(false);bar.setPadding(dp(10),dp(7),dp(10),dp(14));bar.setGravity(Gravity.BOTTOM);
        LinearLayout pill=horizontal();pill.setPadding(dp(3),dp(2),dp(3),dp(2));pill.setMinimumHeight(dp(58));pill.setBackground(shape(panel,36));pill.setElevation(dp(4));
        View plus=iconButton("plusdot","المرفقات وخيارات الإرسال",()->new Ui.Dlg(this).setItems(new String[]{"إرفاق صورة MMS","إرفاق تسجيل صوتي","اختيار شريحة الإرسال"},(d,n)->{if(n==0)openMediaComposer(recipient,"image");else if(n==1)openMediaComposer(recipient,"audio");else Extras.simPicker(this);}).setNegativeButton("إلغاء",null).show());
        pill.addView(plus,new LinearLayout.LayoutParams(dp(40),dp(50)));
        EditText input=new EditText(this);replyField=input;input.setTextColor(ink);input.setHintTextColor(muted);input.setTextSize(15);input.setHint(carrierLabel()+" • رسالة نصية");input.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);input.setBackgroundColor(Color.TRANSPARENT);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);input.setMaxLines(5);input.setPadding(dp(4),dp(8),dp(4),dp(8));input.setText(prefs.getString("draft:"+key,""));pill.addView(input,new LinearLayout.LayoutParams(0,-2,1));
        pill.addView(iconButton("emoji","إضافة رمز تعبيري",()->pickEmoji(input)),new LinearLayout.LayoutParams(dp(38),dp(50)));
        View image=iconButton("image","اختيار صورة MMS",()->openMediaComposer(recipient,"image"));pill.addView(image,new LinearLayout.LayoutParams(dp(38),dp(50)));bar.addView(pill,new LinearLayout.LayoutParams(0,-2,1));
        Glyph send=new Glyph("voice",ink);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(58),dp(58));sp.setMarginStart(dp(8));bar.addView(send,sp);send.setElevation(dp(4));send.setClickable(true);send.setFocusable(true);
        Runnable update=()->{boolean ready=!input.getText().toString().trim().isEmpty();send.setGlyph(ready?"smsSend":"voice",color(ready?(darkMode?"#1B2A4E":"#FFFFFF"):(darkMode?"#F0D5FF":"#392344")));send.setBackground(shape(color(ready?(darkMode?"#B8C7EE":"#0B57D0"):(darkMode?"#514064":"#EED8FA")),50));send.setContentDescription(ready?"إرسال SMS":"تسجيل رسالة صوتية عبر MMS");image.setVisibility(ready?View.GONE:View.VISIBLE);};
        input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){prefs.edit().putString("draft:"+key,s.toString()).apply();update.run();}public void afterTextChanged(Editable e){}});
        send.setOnLongClickListener(v->{if(input.getText().toString().trim().isEmpty())return false;Extras.schedule(this,recipient,input.getText().toString());return true;});
        send.setOnClickListener(v->{String value=input.getText().toString();if(value.trim().isEmpty()){if(voiceHook!=null)voiceHook.run();else openMediaComposer(recipient,"record");return;}try{SendSms.send(this,recipient,value);input.setText("");prefs.edit().remove("draft:"+key).apply();afterSend.run();toast("تم طلب الإرسال");}catch(RuntimeException e){toast(e.getMessage()==null?"تعذر إرسال الرسالة":e.getMessage());}});
        update.run();return bar;
    }
    private class RecordArt extends View {
        private final android.graphics.Paint p=new android.graphics.Paint(3);
        RecordArt(){super(MainActivity.this);}
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);float s=Math.min(getWidth()/300f,getHeight()/140f);
            c.save();c.translate((getWidth()-300*s)/2f,(getHeight()-140*s)/2f);c.scale(s,s);
            p.setStyle(android.graphics.Paint.Style.STROKE);p.setColor(0xFF6BB5F0);p.setStrokeWidth(1.2f);c.drawLine(8,128,292,128,p);
            android.graphics.Path wave=new android.graphics.Path();wave.moveTo(118,90);wave.cubicTo(126,50,142,50,150,80);wave.cubicTo(158,110,170,110,182,70);p.setStrokeWidth(1.8f);c.drawPath(wave,p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(0xFFF1B5B5);c.drawCircle(150,34,9,p);
            p.setColor(0xFF3A3D42);c.drawOval(new android.graphics.RectF(28,36,96,108),p);
            p.setColor(0xFFF0DCC8);c.drawCircle(74,70,18,p);
            p.setColor(0xFF7FCBFF);android.graphics.Path body=new android.graphics.Path();body.moveTo(26,128);body.cubicTo(30,104,46,94,76,94);body.cubicTo(106,94,110,106,112,128);body.close();c.drawPath(body,p);
            p.setColor(0xFFFFFFFF);c.save();c.rotate(14,109,112);c.drawRoundRect(98,96,120,128,4,4,p);c.restore();
            android.graphics.Path shirt=new android.graphics.Path();shirt.moveTo(196,128);shirt.cubicTo(202,98,218,92,236,92);shirt.cubicTo(254,92,272,100,276,128);shirt.close();c.drawPath(shirt,p);
            p.setColor(0xFFC98E64);c.drawCircle(232,72,20,p);
            p.setColor(0xFFFFB92E);android.graphics.Path cap=new android.graphics.Path();cap.moveTo(212,66);cap.cubicTo(212,44,252,36,258,60);cap.close();c.drawPath(cap,p);
            p.setColor(0xFF6DD58C);c.save();c.rotate(45,248,120);c.drawRoundRect(236,108,260,132,6,6,p);c.restore();
            c.restore();
        }
    }
    private View recordButton(String icon,String label,int fill,int fg,String description,Runnable action){
        LinearLayout b=horizontal();b.setGravity(Gravity.CENTER);b.setBackground(shape(fill,34));b.setPadding(dp(10),0,dp(10),0);
        int size=dp(label==null?30:26);b.addView(new Glyph(icon,fg),new LinearLayout.LayoutParams(size,size));
        if(label!=null){TextView t=text(label,15,fg,false);t.setPadding(dp(10),0,0,0);b.addView(t);}
        b.setContentDescription(description);
        if(action!=null){b.setClickable(true);b.setFocusable(true);b.setOnClickListener(v->action.run());}
        return b;
    }
    private void closeRecordPanel(FrameLayout stage,View composer){
        View panel=stage.findViewWithTag("rec");if(panel!=null)stage.removeView(panel);
        FrameLayout.LayoutParams cp=(FrameLayout.LayoutParams)composer.getLayoutParams();cp.bottomMargin=0;composer.setLayoutParams(cp);
        if(rows!=null)rows.setPadding(dp(8),dp(12),dp(8),dp(104));
    }
    private void showRecordPanel(FrameLayout stage,View composer,String to){
        if(stage.findViewWithTag("rec")!=null)return;
        final int ph=Math.max(dp(260),Math.min(dp(370),Math.round(stage.getHeight()*0.46f)));
        int tile=color(darkMode?"#2B2D33":"#E9EEF6");
        LinearLayout panel=vertical();panel.setTag("rec");panel.setPadding(dp(10),0,dp(10),dp(12));
        LinearLayout art=vertical();art.setGravity(Gravity.CENTER);art.setBackground(shape(tile,28));art.setPadding(dp(12),dp(12),dp(12),dp(12));
        art.addView(new RecordArt(),new LinearLayout.LayoutParams(-1,0,1));
        TextView hint=text("انقر لتسجيل صوتك.",15,muted,false);hint.setGravity(Gravity.CENTER);hint.setPadding(0,dp(10),0,0);art.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        panel.addView(art,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout buttons=horizontal();
        View cancel=recordButton("close","إلغاء",tile,ink,"إلغاء",()->closeRecordPanel(stage,composer));
        View mic=recordButton("mic",null,color("#CFCFE0"),color("#1B2A4E"),"تسجيل صوت",()->{closeRecordPanel(stage,composer);openMediaComposer(to,"record");});
        View attach=recordButton("check","إرفاق",tile,ink,"إرفاق",null);attach.setAlpha(0.45f);
        for(View v:new View[]{cancel,mic,attach}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(68),1);lp.setMargins(dp(5),0,dp(5),0);buttons.addView(v,lp);}
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=dp(12);panel.addView(buttons,bp);
        stage.addView(panel,new FrameLayout.LayoutParams(-1,ph,Gravity.BOTTOM));
        FrameLayout.LayoutParams cp=(FrameLayout.LayoutParams)composer.getLayoutParams();cp.bottomMargin=ph;composer.setLayoutParams(cp);
        if(rows!=null)rows.setPadding(dp(8),dp(12),dp(8),ph+dp(104));
        if(scroller!=null)scroller.post(()->scroller.fullScroll(View.FOCUS_DOWN));
    }
    private void renderThread(){
        if(active==null)return;String k=active;List<Store.Item> items=thread(k);if(items.isEmpty()){home();return;}Store.Item latest=items.get(0);
        renderedThread=k;replyField=null;voiceHook=null;base();root.setPadding(0,0,0,0);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());v.setPadding(a.left,a.top,a.right,Math.max(a.bottom,ime.bottom));return WindowInsets.CONSUMED;});root.requestApplyInsets();}
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        chrome(panel);
        LinearLayout header=horizontal();header.setPadding(dp(10),dp(8),dp(10),dp(8));
        header.addView(iconButton("back","رجوع",this::home),new LinearLayout.LayoutParams(dp(46),dp(48)));
        Glyph avatar=new Glyph("person",darkMode?color("#AAB0BA"):color("#AEB3B8"));avatar.setBackground(shape(darkMode?color("#32353B"):color("#EDEEF1"),50));header.addView(avatar,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView name=text(title(latest),24,ink,false);localThreadTitle=latest.local?name:null;rightName(name,title(latest));name.setMaxLines(1);name.setEllipsize(TextUtils.TruncateAt.END);name.setPadding(dp(10),0,dp(8),0);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(canReply(latest))header.addView(iconButton("phone","فتح الاتصال",()->dial(latest.address)),new LinearLayout.LayoutParams(dp(46),dp(48)));
        header.addView(iconButton("menu","خيارات المحادثة",()->new Ui.Dlg(this).setItems(new String[]{"إدارة المحادثة","البحث داخل المحادثة","الرسائل المميزة بنجمة","حجم خط المحادثة"},(d,n)->{if(n==0)threadMenu(k);else if(n==1)searchThread(k);else if(n==2)showStarred();else chooseTextSize();}).show()),new LinearLayout.LayoutParams(dp(44),dp(48)));add(root,header,0);
        if(latest.local){TextView provenance=text("رسائل محلية · ليست SMS"+(notificationSource(latest).isEmpty()?"":" · المصدر: "+notificationSource(latest)),12,accent,true);provenance.setGravity(Gravity.CENTER);provenance.setPadding(dp(12),dp(5),dp(12),dp(8));add(root,provenance,0);}
        scroller=new ScrollView(this);scroller.setFillViewport(true);scroller.setVerticalScrollBarEnabled(false);scroller.setBackground(topCard(bg));scroller.setClipToOutline(true);rows=vertical();boolean replyable=canReply(latest)&&Store.isDefault(this)&&smsReady();rows.setPadding(dp(8),dp(12),dp(8),dp(replyable?104:12));scroller.addView(rows,new ScrollView.LayoutParams(-1,-2));FrameLayout stage=new FrameLayout(this);stage.setClipChildren(false);stage.addView(scroller,new FrameLayout.LayoutParams(-1,-1));root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        if(replyable){
            final String to=cleanRecipient(latest.address);LinearLayout composer=makeComposer(k,to,this::refreshLater);stage.addView(composer,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));voiceHook=()->showRecordPanel(stage,composer,to);
        }else {TextView info=text(latest.local?"هذه المحادثة مخصصة لاستقبال الرسائل المحلية":"لا يمكن الرد على هذا المرسل",13,muted,false);info.setGravity(Gravity.CENTER);info.setPadding(dp(12),dp(14),dp(12),dp(14));add(root,info,0);}
        root.setFocusableInTouchMode(true);root.requestFocus();refreshThreadMessages(true);
    }
    private void refreshThreadMessages(boolean initial){
        if(active==null||!active.equals(renderedThread)||rows==null)return;
        final String threadKey=active;final int gen=++threadGen;
        io.execute(()->{
            List<Store.Item> loaded;try{loaded=thread(threadKey);}catch(RuntimeException e){return;}
            final List<Store.Item> data=loaded;if(!data.isEmpty())title(data.get(0));
            runOnUiThread(()->{if(gen==threadGen&&!isFinishing()&&threadKey.equals(active)&&threadKey.equals(renderedThread)&&rows!=null)buildThreadMessages(data,initial);});
        });
    }
    private void buildThreadMessages(List<Store.Item> source,boolean initial){
        if(source.isEmpty()){home();return;}
        List<Store.Item> items=new ArrayList<>(source);
        String visibleHeading=title(items.get(0));
        if(localThreadTitle!=null&&items.get(0).local)localThreadTitle.setText(visibleHeading);
        final ScrollView view=scroller;
        int previous=view.getScrollY();
        boolean follow=initial||rows.getHeight()-view.getHeight()-previous<dp(90);
        final String carrierName=carrierLabel();final java.text.SimpleDateFormat dayFormat=new java.text.SimpleDateFormat("EEEE، d MMMM yyyy",new Locale("ar"));final DateFormat timeFormat=DateFormat.getTimeInstance(DateFormat.SHORT,new Locale("ar"));final int textSize=prefs.getInt("message_text_size",16);
        rows.removeAllViews();Collections.reverse(items);String previousDay="";
        for(Store.Item m:items){
            String day=dayFormat.format(new Date(m.date));
            if(!day.equals(previousDay)){TextView date=text(day,12,muted,false);date.setGravity(Gravity.CENTER);date.setPadding(dp(12),dp(6),dp(12),dp(6));LinearLayout.LayoutParams dayP=new LinearLayout.LayoutParams(-2,-2);dayP.gravity=Gravity.CENTER_HORIZONTAL;dayP.topMargin=dp(8);dayP.bottomMargin=dp(16);rows.addView(date,dayP);previousDay=day;}
            boolean sent=!m.local&&m.type!=Telephony.Sms.MESSAGE_TYPE_INBOX;
            LinearLayout wrap=vertical();wrap.setGravity(sent?Gravity.END:Gravity.START);
            LinearLayout bubble=vertical();bubble.setPadding(dp(16),dp(13),dp(16),dp(13));bubble.setBackground(shape(color(sent?(darkMode?"#A8BDFF":"#0B57D0"):(darkMode?"#1F1F23":"#F0F4F9")),22));
            TextView body=text(bodyWithoutRepeatedHeading(m,visibleHeading),textSize,sent?color(darkMode?"#10245C":"#FFFFFF"):ink,false);body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);body.setLineSpacing(dp(3),1f);body.setMaxWidth(Math.max(dp(110),(int)(getResources().getDisplayMetrics().widthPixels*0.78)-dp(32)));body.setGravity(Gravity.START);bubble.addView(body,new LinearLayout.LayoutParams(-2,-2));
            wrap.addView(bubble,new LinearLayout.LayoutParams(-2,-2));bubble.setOnLongClickListener(v->{messageMenu(m);return true;});
            String stamp=timeFormat.format(new Date(m.date));
            android.text.SpannableStringBuilder metaText=new android.text.SpannableStringBuilder();if(isStarred(m))metaText.append("★ · ");
            if(!m.local&&!sent){int from=metaText.length();metaText.append(carrierName);metaText.setSpan(new android.text.style.ForegroundColorSpan(color(darkMode?"#F28B7D":"#C5392B")),from,metaText.length(),0);metaText.append(" • ").append(stamp);}
            else metaText.append(stamp).append(" · ").append(m.local?localCaption(m):status(m));
            TextView meta=text("",11,muted,false);meta.setText(metaText);meta.setPadding(dp(7),dp(4),dp(7),0);wrap.addView(meta,new LinearLayout.LayoutParams(-2,-2));add(rows,wrap,12);
        }
        view.post(()->{if(view==scroller){if(follow)view.fullScroll(View.FOCUS_DOWN);else view.scrollTo(0,previous);}});
    }
    private String starKey(Store.Item m){return "star:"+(m.local?"local:":"sms:")+m.id+":"+m.date;}
    private boolean isStarred(Store.Item m){return prefs.getBoolean(starKey(m),false);}
    private void toggleStar(Store.Item m){boolean next=!isStarred(m);prefs.edit().putBoolean(starKey(m),next).apply();toast(next?"تم تمييز الرسالة بنجمة":"أزيلت النجمة");if(active!=null)refreshThreadMessages(false);else renderHomeRows();}
    private void showStarred(){
        ArrayList<Store.Item> found=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
        for(Store.Item m:all())if(isStarred(m)){found.add(m);names.add(title(m)+"\n"+(m.body==null?"":m.body));}
        AlertDialog.Builder d=new Ui.Dlg(this).setTitle("الرسائل المميزة بنجمة").setNegativeButton("إغلاق",null);
        if(found.isEmpty())d.setMessage("اضغط مطولًا على أي رسالة لتمييزها بنجمة.");else d.setItems(names.toArray(new String[0]),(x,n)->{active=key(found.get(n));renderThread();});d.show();
    }
    private void chooseTextSize(){
        String[] choices={"صغير","عادي","كبير","كبير جدًا"};int[] sizes={14,16,19,22};int chosen=1;for(int i=0;i<sizes.length;i++)if(sizes[i]==prefs.getInt("message_text_size",16))chosen=i;
        new Ui.Dlg(this).setTitle("حجم نص الرسائل").setSingleChoiceItems(choices,chosen,(d,n)->{prefs.edit().putInt("message_text_size",sizes[n]).apply();d.dismiss();if(active!=null)refreshThreadMessages(false);}).setNegativeButton("إلغاء",null).show();
    }
    private void searchThread(String k){
        EditText input=new EditText(this);input.setHint("كلمة من الرسالة");input.setSingleLine(true);
        new Ui.Dlg(this).setTitle("البحث داخل المحادثة").setView(input).setNegativeButton("إلغاء",null).setPositiveButton("بحث",(d,w)->{
            String term=input.getText().toString().trim().toLowerCase(Locale.ROOT);if(term.isEmpty())return;
            ArrayList<Store.Item> found=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
            for(Store.Item m:thread(k))if(m.body!=null&&m.body.toLowerCase(Locale.ROOT).contains(term)){found.add(m);labels.add(m.body);}
            AlertDialog.Builder results=new Ui.Dlg(this).setTitle("نتائج البحث ("+found.size()+")").setNegativeButton("إغلاق",null);
            if(found.isEmpty())results.setMessage("لا توجد نتائج.");else results.setItems(labels.toArray(new String[0]),(x,n)->messageMenu(found.get(n)));results.show();
        }).show();
    }
    private void messageMenu(Store.Item m){
        String body=m.body==null?"":m.body;
        ArrayList<String> opts=new ArrayList<>(Arrays.asList("نسخ النص","مشاركة النص","إعادة توجيه كرسالة SMS",isStarred(m)?"إزالة النجمة":"تمييز بنجمة","تفاصيل الرسالة"));
        if(!m.local)opts.add("حذف الرسالة");if(!m.local&&m.type==Telephony.Sms.MESSAGE_TYPE_FAILED)opts.add("إعادة محاولة الإرسال");
        new Ui.Dlg(this).setItems(opts.toArray(new String[0]),(d,n)->{
            if(n==0){android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);cm.setPrimaryClip(ClipData.newPlainText("رسالة",body));toast("تم النسخ");}
            else if(n==1)startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,body),"مشاركة الرسالة"));
            else if(n==2)compose("",body);
            else if(n==3)toggleStar(m);
            else if(n==4)new Ui.Dlg(this).setTitle("تفاصيل الرسالة").setMessage(title(m)+"\n"+status(m)+"\n"+java.text.DateFormat.getDateTimeInstance().format(new Date(m.date))).setPositiveButton("إغلاق",null).show();
            else if(n==5)confirmDelete(Collections.singletonList(m),false);else if(n==6)compose(m.address,body);
        }).show();
    }
    private void settings(){new Ui.Dlg(this).setTitle("الإعدادات").setItems(new String[]{"تطبيق الرسائل الافتراضي","السماح بالإشعارات","صوت وخصوصية الإشعارات","تجربة رسالة محلية","عرض أسماء جهات الاتصال","شريحة الإرسال","الأرقام المحظورة","الرسائل المجدولة","نسخ احتياطي SMS","استعادة SMS","ربط إشعارات التطبيق الأساسي","حول التطبيق"},(d,n)->{switch(n){case 0:requestRole();break;case 1:requestNotifications();break;case 2:startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));break;case 3:testLocal();break;case 4:contactsPermission();break;case 5:Extras.simPicker(this);break;case 6:Extras.blockList(this,this::home);break;case 7:Extras.scheduledList(this);break;case 8:Extras.backup(this);break;case 9:Extras.restore(this);break;case 10:NotificationBridge.configure(this);break;default:new Ui.Dlg(this).setTitle("الرسائل — نسخة مطوّرة تجريبية").setMessage("رسائل SMS تحفظ في مخزن أندرويد. الرسائل المحلية تحفظ منفصلة وتتميز بوضوح. لا يوجد رفع للبيانات. يدعم معاينة MMS المحفوظة، وإرسال صور ونصوص MMS وتنزيلها يدويًا بصورة تجريبية في قسم مستقل. لا يدعم RCS. اختبر التطبيق قبل اعتماده.").setPositiveButton("إغلاق",null).show();}}).show();}
    private boolean smsReady(){return checkSelfPermission(Manifest.permission.READ_SMS)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.SEND_SMS)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.RECEIVE_SMS)==PackageManager.PERMISSION_GRANTED;}
    private void requestSmsPermissions(){ArrayList<String> missing=new ArrayList<>();for(String p:new String[]{Manifest.permission.READ_SMS,Manifest.permission.SEND_SMS,Manifest.permission.RECEIVE_SMS,Manifest.permission.RECEIVE_MMS,Manifest.permission.RECEIVE_WAP_PUSH})if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),11);else finishActivation();}
    private void finishActivation(){if(active==null)home();else renderThread();if(Store.isDefault(this)&&smsReady()&&afterActivation!=null){Runnable action=afterActivation;afterActivation=null;handler.post(action);}}
    private void requestRole(){RoleManager rm=getSystemService(RoleManager.class);if(rm==null||!rm.isRoleAvailable(RoleManager.ROLE_SMS)){toast("الجهاز لا يدعم الدور");return;}if(rm.isRoleHeld(RoleManager.ROLE_SMS)){requestSmsPermissions();return;}new Ui.Dlg(this).setTitle("تفعيل SMS").setMessage("نسخة تجريبية؛ دعم MMS الجديد غير مختبر، ولا يدعم RCS. تستطيع العودة لتطبيق الرسائل السابق من إعدادات أندرويد.").setNegativeButton("إلغاء",null).setPositiveButton("متابعة",(d,w)->startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS),10)).show();}
    private void requestNotifications(){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},12);else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==81){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&pendingMediaRecipient!=null){final android.net.Uri chosen=data.getData();final String to=pendingMediaRecipient;final EditText input=replyField;final String message=input==null?"":input.getText().toString();LinearLayout preview=vertical();String mime=getContentResolver().getType(chosen);if(mime!=null&&mime.startsWith("image/")){ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setMaxHeight(dp(240));image.setImageURI(chosen);preview.addView(image,new LinearLayout.LayoutParams(-1,dp(240)));}preview.addView(text("إرسال المرفق عبر MMS؟ قد تطبق رسوم.",15,ink,false));new Ui.Dlg(this).setTitle("معاينة المرفق").setView(preview).setNegativeButton("إلغاء",null).setPositiveButton("إرسال",(d,w)->{if(mediaSending)return;mediaSending=true;io.execute(()->{try{MmsFeature.sendMedia(this,to,message,chosen);runOnUiThread(()->{mediaSending=false;if(input!=null&&input.getText().toString().equals(message))input.setText("");toast("تم طلب إرسال MMS");refreshLater();});}catch(Exception e){runOnUiThread(()->{mediaSending=false;toast("تعذر إرسال المرفق");});}});}).show();}pendingMediaRecipient=null;return;}if((req==31||req==32)&&result==RESULT_OK&&data!=null&&data.getData()!=null){Extras.transfer(this,req,data.getData(),this::home);return;}if(req==10&&Store.isDefault(this)){observe();requestSmsPermissions();return;}if(req==10)afterActivation=null;if(active==null)home();}
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grants){super.onRequestPermissionsResult(req,p,grants);contactNames.clear();observe();if(req==11){if(!smsReady()){afterActivation=null;toast("اسمح بصلاحيات الرسائل من إعدادات التطبيق");}finishActivation();}else refreshLater();if(req==17&&recipientScreen){openRecipients(recipientField==null?"":recipientField.getText().toString());return;}if(req==16&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)Extras.simPicker(this);}
    private void observe(){if(!observing&&Store.isDefault(this)){try{getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI,true,observer);observing=true;}catch(SecurityException ignored){}}}
    @Override protected void onResume(){super.onResume();NotificationBridge.checkConnection(this);if(System.currentTimeMillis()-namesCleared>60000){contactNames.clear();namesCleared=System.currentTimeMillis();}if(lastDefault!=Store.isDefault(this)||lastReady!=smsReady()){lastDefault=Store.isDefault(this);lastReady=smsReady();if(active==null)home();else renderThread();}if(!registered){IntentFilter f=new IntentFilter("com.local.messages.REFRESH");if(Build.VERSION.SDK_INT>=33)registerReceiver(refresh,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(refresh,f,"com.local.messages.permission.DELIVER_LOCAL",null);registered=true;}observe();refreshLater();}
    @Override protected void onPause(){handler.removeCallbacks(refreshUi);handler.removeCallbacks(searchRefresh);if(registered){unregisterReceiver(refresh);registered=false;}if(observing){getContentResolver().unregisterContentObserver(observer);observing=false;}super.onPause();}
    @Override protected void onDestroy(){io.shutdownNow();super.onDestroy();}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleIntent(i);}
    private void handleIntent(Intent i){if(i==null)return;if(i.hasExtra("open_message_id")){long id=i.getLongExtra("open_message_id",-1);boolean local=i.getBooleanExtra("open_local",false);for(Store.Item m:all())if(m.id==id&&m.local==local){active=key(m);markThread(active);renderThread();return;}}if(Intent.ACTION_SENDTO.equals(i.getAction())&&i.getData()!=null){String scheme=i.getData().getScheme();if("sms".equals(scheme)||"smsto".equals(scheme)){String a=i.getData().getSchemeSpecificPart();if(a!=null&&a.contains("?"))a=a.substring(0,a.indexOf('?'));compose(a,i.getStringExtra("sms_body"));}else if("mms".equals(scheme)||"mmsto".equals(scheme)){if(Store.isDefault(this))startActivity(new Intent(this,MmsFeature.class));else requestRole();}else toast("نوع الرسالة غير مدعوم");}}
    private void compose(String address,String body){if(!Store.isDefault(this)||!smsReady()){afterActivation=()->compose(address,body);requestRole();return;}LinearLayout fields=vertical();fields.setPadding(dp(20),dp(8),dp(20),0);EditText phone=new EditText(this);phone.setHint("رقم المستلم");phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);phone.setText(address);fields.addView(phone);EditText message=new EditText(this);message.setHint("نص SMS");message.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);message.setMinLines(3);message.setText(body);fields.addView(message);AlertDialog dialog=new Ui.Dlg(this).setTitle("رسالة جديدة").setMessage("الإرسال عبر الشريحة؛ قد تطبق رسوم. قد تنقسم الرسالة الطويلة إلى عدة أجزاء تُحسب كل منها بحسب شركة الاتصالات.").setView(fields).setNegativeButton("إلغاء",null).setNeutralButton("جدولة",(d,w)->Extras.schedule(this,phone.getText().toString().replace(" ",""),message.getText().toString())).setPositiveButton("إرسال",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{SendSms.send(this,phone.getText().toString().replace(" ",""),message.getText().toString());dialog.dismiss();refreshLater();toast("تم طلب الإرسال");}catch(RuntimeException e){toast(e.getMessage()==null?"تعذر الإرسال":e.getMessage());}}));dialog.show();}
    private void testLocal(){String body="رسالة اختبار محلية — ليست SMS حقيقية.";try(Store db=new Store(this)){long id=db.add(body);Notices.show(this,true,"التطبيق الأساسي (اختبار)",body,id);}filter=0;query="";home();}
    @Override public void onBackPressed(){if(recipientScreen||composingNew||active!=null)home();else super.onBackPressed();}
}
