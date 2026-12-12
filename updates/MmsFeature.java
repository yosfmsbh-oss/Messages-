package com.local.messages;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.view.*;
import android.widget.*;
import com.example.android.mmslib.pdu.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

public class MmsFeature extends Activity {
    static final int LIMIT=2*1024*1024;
    static final String PREF="mms_private_index", ACTION="com.local.messages.MMS_RESULT";
    private LinearLayout list;
    private EditText number,message;
    private Uri attachment;
    private TextView selection;
    static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static String string(byte[] b){return b==null?"":new String(b,StandardCharsets.UTF_8);}
    static File file(Context c,String id){
        if(id==null||!id.matches("[a-f0-9-]{36}"))throw new IllegalArgumentException("Invalid file");
        File dir=new File(c.getFilesDir(),"mms-pdu");dir.mkdirs();return new File(dir,id+".pdu");
    }
    static Uri uri(Context c,String id){return Uri.parse("content://"+c.getPackageName()+".mmsfiles/"+id);}
    static byte[] read(InputStream in,int max)throws IOException{
        if(in==null)throw new IOException("No input");try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=input.read(b))!=-1){if(out.size()+n>max)throw new IOException("File too large");out.write(b,0,n);}return out.toByteArray();
        }
    }
    static void save(Context c,String id,JSONObject data){c.getSharedPreferences(PREF,MODE_PRIVATE).edit().putString(id,data.toString()).commit();}
    static JSONObject load(Context c,String id)throws Exception{return new JSONObject(c.getSharedPreferences(PREF,MODE_PRIVATE).getString(id,"{}"));}
    static void status(Context c,String id,String s){try{JSONObject j=load(c,id);j.put("status",s);save(c,id,j);}catch(Exception ignored){}}
    static JSONObject entry(String address,String s)throws Exception{return new JSONObject().put("address",address).put("status",s).put("date",System.currentTimeMillis());}
    static SmsManager manager(int sub){return SubscriptionManager.isValidSubscriptionId(sub)?SmsManager.getSmsManagerForSubscriptionId(sub):SmsManager.getDefault();}
    static PendingIntent result(Context c,String id,String op){Intent i=new Intent(c,Result.class).setAction(ACTION).setData(uri(c,id)).putExtra("id",id).putExtra("op",op);return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    static void notice(Context c,String label,String body,String id){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("mms","رسائل الوسائط MMS",NotificationManager.IMPORTANCE_DEFAULT));
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        PendingIntent pi=PendingIntent.getActivity(c,0,new Intent(c,MmsFeature.class).setData(uri(c,id)).putExtra("open_mms_id",id),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify("mms",id.hashCode(),new Notification.Builder(c,"mms").setSmallIcon(R.drawable.ic_messages).setContentTitle(label).setContentText(body).setContentIntent(pi).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).build());
    }
    public static class Files extends ContentProvider{
        @Override public boolean onCreate(){return true;}
        @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
            if(u.getPathSegments().size()!=1)throw new FileNotFoundException();
            return ParcelFileDescriptor.open(file(getContext(),u.getLastPathSegment()),ParcelFileDescriptor.parseMode(mode));
        }
        @Override public String getType(Uri u){return "application/vnd.wap.mms-message";}
        @Override public Cursor query(Uri u,String[] projection,String s,String[] args,String order){
            File f=file(getContext(),u.getLastPathSegment());String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
            MatrixCursor c=new MatrixCursor(cols);Object[] vals=new Object[cols.length];for(int i=0;i<cols.length;i++)vals[i]=OpenableColumns.SIZE.equals(cols[i])?f.length():OpenableColumns.DISPLAY_NAME.equals(cols[i])?f.getName():null;c.addRow(vals);return c;
        }
        @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
        @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
        @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    }
    public static class Push extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            if(!Store.isDefault(c)||!"android.provider.Telephony.WAP_PUSH_DELIVER".equals(i.getAction()))return;
            byte[] raw=i.getByteArrayExtra("data");if(raw==null||raw.length>65536)return;
            try{
                GenericPdu p=new PduParser(raw,true).parse();if(!(p instanceof NotificationInd))return;
                NotificationInd n=(NotificationInd)p;String url=string(n.getContentLocation());Uri location=Uri.parse(url);
                if(!("http".equalsIgnoreCase(location.getScheme())||"https".equalsIgnoreCase(location.getScheme()))||location.getHost()==null||location.getUserInfo()!=null)return;
                String id=UUID.nameUUIDFromBytes(raw).toString();if(c.getSharedPreferences(PREF,MODE_PRIVATE).contains(id))return;
                String address=n.getFrom()==null?"مرسل غير معروف":n.getFrom().getString();
                JSONObject j=entry(address,"بانتظار التنزيل").put("url",url).put("sub",i.getIntExtra("subscription",SubscriptionManager.getDefaultSmsSubscriptionId())).put("incoming",true);
                save(c,id,j);if(!Extras.blocked(c,address))notice(c,"رسالة MMS واردة","افتح الرسائل لتنزيل الوسائط",id);
            }catch(Exception ignored){}
        }
    }
    public static class Result extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            if(!ACTION.equals(i.getAction()))return;String id=i.getStringExtra("id"),op=i.getStringExtra("op");if(id==null||!id.matches("[a-f0-9-]{36}"))return;
            boolean download="download".equals(op),ok=getResultCode()==Activity.RESULT_OK;
            if(download&&ok){try{GenericPdu p=new PduParser(read(new FileInputStream(file(c,id)),LIMIT),true).parse();ok=p instanceof RetrieveConf;}catch(Exception e){ok=false;}}
            status(c,id,ok?(download?"تم التنزيل":"تم الإرسال"):(download?"تعذر التنزيل":"تعذر الإرسال")+" ("+getResultCode()+")");
            notice(c,"MMS",ok?(download?"تم تنزيل الرسالة":"أبلغ النظام بنجاح الإرسال"):(download?"تعذر تنزيل الرسالة":"تعذر إرسال الرسالة"),id);
        }
    }
    int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    TextView label(String t){TextView v=new TextView(this);v.setText(t);v.setTextSize(16);v.setPadding(dp(8),dp(8),dp(8),dp(8));return v;}
    Button button(String t,Runnable r){Button b=new Button(this);b.setText(t);b.setOnClickListener(v->r.run());return b;}
    @Override public void onCreate(Bundle state){if((getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES)setTheme(android.R.style.Theme_Material_NoActionBar);super.onCreate(state);if(!Store.isDefault(this)){finish();return;}home();String id=getIntent().getStringExtra("open_mms_id");if(id!=null&&id.matches("[a-f0-9-]{36}"))details(id);else if(getIntent().hasExtra("recipient")){compose();String mode=getIntent().getStringExtra("attachment_mode");if("record".equals(mode)||"audio".equals(mode)||"image".equals(mode))getWindow().getDecorView().post(()->openAttachment(mode));}}
    @Override public void onResume(){super.onResume();if(list!=null&&number==null)refresh();}
    void home(){number=null;attachment=null;LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(28),dp(16),dp(16));root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView title=label("رسائل الوسائط MMS");title.setTextSize(26);root.addView(title);
        root.addView(label("نسخة تجريبية • عبر الشريحة • قد تطبق رسوم. التنزيل يدوي، والرسائل الجديدة محفوظة محليًا."));
        root.addView(button("+ إرسال صورة أو نص MMS",this::compose));root.addView(button("تحديث القائمة",this::refresh));
        ScrollView sc=new ScrollView(this);list=new LinearLayout(this);list.setOrientation(1);sc.addView(list);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);refresh();
    }
    void refresh(){if(list==null)return;list.removeAllViews();ArrayList<String> ids=new ArrayList<>(getSharedPreferences(PREF,MODE_PRIVATE).getAll().keySet());
        ids.sort((a,b)->{try{return Long.compare(load(this,b).optLong("date"),load(this,a).optLong("date"));}catch(Exception e){return 0;}});
        for(String id:ids)try{JSONObject j=load(this,id);String s=j.optString("status");TextView row=label(j.optString("address")+"\n"+s+" • "+new java.util.Date(j.optLong("date")));row.setOnClickListener(v->details(id));list.addView(row);View line=new View(this);line.setBackgroundColor(0x55777777);list.addView(line,new LinearLayout.LayoutParams(-1,1));}catch(Exception ignored){}
        if(ids.isEmpty())list.addView(label("لا توجد رسائل MMS جديدة."));
    }
    void details(String id){try{
        JSONObject j=load(this,id);String s=j.optString("status");if(j.optBoolean("incoming")&&(s.startsWith("بانتظار")||s.startsWith("تعذر التنزيل"))){
            new Ui.Dlg(this).setTitle("تنزيل رسالة MMS").setMessage("قد يتطلب التنزيل بيانات الجوال وقد تطبق رسوم.").setNegativeButton("إلغاء",null).setPositiveButton("تنزيل",(d,w)->download(id)).show();return;
        }
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.addView(label(s));ScrollView sc=new ScrollView(this);sc.addView(body);
        if(file(this,id).exists()){
            GenericPdu p=new PduParser(read(new FileInputStream(file(this,id)),LIMIT),true).parse();
            PduBody parts=p instanceof RetrieveConf?((RetrieveConf)p).getBody():p instanceof SendReq?((SendReq)p).getBody():null;
            if(parts!=null)for(int x=0;x<parts.getPartsNum();x++){PduPart part=parts.getPart(x);String mime=string(part.getContentType());byte[] data=part.getData();if(data==null)continue;
                if(mime.equals("text/plain"))body.addView(label(string(data)));
                else if(mime.startsWith("image/")){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,o);o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1200&&o.inSampleSize<1024)o.inSampleSize*=2;o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,o);if(b!=null){ImageView v=new ImageView(this);v.setImageBitmap(b);v.setAdjustViewBounds(true);v.setContentDescription("صورة MMS");body.addView(v);}}
                else if(mime.startsWith("audio/"))body.addView(button("تشغيل التسجيل",()->playAudio(data)));else if(!mime.equals("application/smil"))body.addView(label("مرفق: "+mime+" (لا توجد معاينة)"));
            }
        }
        new Ui.Dlg(this).setTitle(j.optString("address")).setView(sc).setPositiveButton("إغلاق",null).show();
    }catch(Exception e){Toast.makeText(this,"تعذر عرض الرسالة",Toast.LENGTH_SHORT).show();}}
    private android.media.MediaPlayer player;
    private File playbackFile;
    private void stopAudio(){if(player!=null){player.release();player=null;}if(playbackFile!=null){playbackFile.delete();playbackFile=null;}}
    private void playAudio(byte[] data){stopAudio();try{playbackFile=File.createTempFile("voice",".audio",getCacheDir());try(FileOutputStream out=new FileOutputStream(playbackFile)){out.write(data);}player=new android.media.MediaPlayer();player.setDataSource(playbackFile.getAbsolutePath());player.setOnCompletionListener(p->stopAudio());player.setOnErrorListener((p,w,e)->{stopAudio();return true;});player.prepare();player.start();}catch(Exception e){stopAudio();Toast.makeText(this,"تعذر تشغيل التسجيل",Toast.LENGTH_SHORT).show();}}
    @Override protected void onPause(){stopAudio();super.onPause();}
    void download(String id){try{if(!Store.isDefault(this))return;JSONObject j=load(this,id);status(this,id,"جارٍ التنزيل");manager(j.optInt("sub",-1)).downloadMultimediaMessage(this,j.getString("url"),uri(this,id),null,result(this,id,"download"));refresh();}catch(Exception e){status(this,id,"تعذر التنزيل");refresh();}}
    private void openAttachment(String mode){
        try{
            if("record".equals(mode))startActivityForResult(new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION),23);
            else if("audio".equals(mode))startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE),22);
            else pickImage();
        }catch(ActivityNotFoundException e){Toast.makeText(this,"لا يوجد تطبيق مناسب؛ اختر مرفقًا محفوظًا",Toast.LENGTH_LONG).show();}
    }
    void pickImage(){Intent picker=new Intent("android.provider.action.PICK_IMAGES").setType("image/*");try{startActivityForResult(picker,21);}catch(ActivityNotFoundException e){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),21);}}
    void compose(){LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(28),dp(16),dp(16));root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(label("رسالة MMS جديدة"));number=new EditText(this);number.setHint("رقم المستلم");number.setInputType(android.text.InputType.TYPE_CLASS_PHONE);number.setText(getIntent().getStringExtra("recipient"));root.addView(number);message=new EditText(this);message.setHint("نص الرسالة");message.setMinLines(3);root.addView(message);selection=label("لا توجد صورة");root.addView(selection);root.addView(button("اختيار صورة JPEG أو PNG",this::pickImage));
        root.addView(button("اختيار تسجيل صوتي",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE),22)));root.addView(button("تسجيل صوت",()->{try{startActivityForResult(new Intent(android.provider.MediaStore.Audio.Media.RECORD_SOUND_ACTION),23);}catch(ActivityNotFoundException e){Toast.makeText(this,"لا يوجد مسجل صوت؛ اختر تسجيلًا محفوظًا",Toast.LENGTH_LONG).show();}}));
        root.addView(button("إرسال MMS",()->{String n=number.getText().toString().replace(" ",""),m=message.getText().toString();if(!n.matches("[+]?[0-9]{3,20}")||(m.trim().isEmpty()&&attachment==null)){Toast.makeText(this,"أدخل رقمًا ونصًا أو صورة",Toast.LENGTH_SHORT).show();return;}Uri chosen=attachment;new Ui.Dlg(this).setTitle("تأكيد الإرسال").setMessage("إرسال رسالة وسائط إلى "+n+"؟ قد تطبق رسوم من شركة الاتصالات.").setNegativeButton("إلغاء",null).setPositiveButton("إرسال",(d,w)->send(n,m,chosen)).show();}));root.addView(button("رجوع",this::home));setContentView(root);
    }
    @Override protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);if((req==21||req==22||req==23)&&res==RESULT_OK&&data!=null&&selection!=null){attachment=data.getData();selection.setText(req==21?"تم اختيار صورة":"تم اختيار صوت");}}
    static PduPart part(String mime,String name,byte[] data){PduPart p=new PduPart();p.setContentType(bytes(mime));p.setContentId(bytes(name));p.setContentLocation(bytes(name));p.setName(bytes(name));p.setData(data);if("text/plain".equals(mime))p.setCharset(CharacterSets.UTF_8);return p;}
    void send(String n,String m,Uri chosen){
        new Thread(()->{try{sendMedia(this,n,m,chosen);runOnUiThread(()->{if(!isFinishing())home();});}catch(Exception e){runOnUiThread(()->{if(!isFinishing())new Ui.Dlg(this).setMessage("تعذر تجهيز MMS. تحقق من حجم المرفق والشريحة.").setPositiveButton("موافق",null).show();});}}).start();
    }
    static byte[] compressImage(Context c,Uri uri)throws IOException{
        BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
        try(InputStream in=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opt);}
        if(opt.outWidth<=0||opt.outHeight<=0)throw new IOException("Invalid image");
        opt.inSampleSize=1;while(Math.max(opt.outWidth,opt.outHeight)/opt.inSampleSize>1600)opt.inSampleSize*=2;
        opt.inJustDecodeBounds=false;
        Bitmap bitmap;try(InputStream in=c.getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,opt);}
        if(bitmap==null)throw new IOException("Invalid image");
        try{for(int round=0;round<6;round++){for(int quality=85;quality>=35;quality-=10){ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,quality,out);if(out.size()<=250*1024)return out.toByteArray();}Bitmap smaller=Bitmap.createScaledBitmap(bitmap,Math.max(1,bitmap.getWidth()*3/4),Math.max(1,bitmap.getHeight()*3/4),true);if(smaller!=bitmap){bitmap.recycle();bitmap=smaller;}}throw new IOException("Image too large");}finally{bitmap.recycle();}
    }
    static void sendMedia(Context c,String n,String m,Uri chosen)throws Exception{
        if(!Store.isDefault(c))throw new IOException("SMS role required");
        String id=UUID.randomUUID().toString();PduBody body=new PduBody();String selectedMime=chosen==null?null:c.getContentResolver().getType(chosen);boolean audio=selectedMime!=null&&selectedMime.startsWith("audio/");String smil="<smil><body><par>"+(chosen==null?"":audio?"<audio src='audio'/>":"<img src='photo'/>")+(m.isEmpty()?"":"<text src='text.txt'/>")+"</par></body></smil>";body.addPart(part("application/smil","smil.xml",bytes(smil)));
            if(!m.isEmpty())body.addPart(part("text/plain","text.txt",bytes(m)));
            if(chosen!=null){String mime=c.getContentResolver().getType(chosen);if(mime==null||(!mime.startsWith("image/")&&!mime.startsWith("audio/")))throw new IOException("اختر صورة أو تسجيلًا صوتيًا");byte[] image;if(mime.startsWith("image/")){image=compressImage(c,chosen);mime="image/jpeg";}else image=read(c.getContentResolver().openInputStream(chosen),250*1024);body.addPart(part(mime,mime.startsWith("audio/")?"audio":"photo",image));}
            SendReq req=new SendReq();req.setTo(new EncodedStringValue[]{new EncodedStringValue(n)});req.setDate(System.currentTimeMillis()/1000);req.setBody(body);
            byte[] raw=new PduComposer(c,req).make();if(raw==null||raw.length>300*1024)throw new IOException("الرسالة كبيرة أو تعذر ترميزها");
            try(FileOutputStream out=new FileOutputStream(file(c,id))){out.write(raw);}save(c,id,entry(n,"جارٍ الإرسال").put("incoming",false));
            try{manager(Extras.prefs(c).getInt("sms_sim",SubscriptionManager.getDefaultSmsSubscriptionId())).sendMultimediaMessage(c,uri(c,id),null,null,result(c,id,"send"));}catch(RuntimeException e){status(c,id,"تعذر الإرسال");throw e;}
    }
    @Override public void onBackPressed(){if(number!=null)home();else super.onBackPressed();}
}
