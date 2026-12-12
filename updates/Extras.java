package com.local.messages;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.provider.Telephony;
import android.telephony.*;
import android.database.Cursor;
import android.os.Build;
import android.widget.*;
import java.util.*;
import java.io.*;
import org.json.*;

final class Extras {
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("conversation_settings",0);}
    static String normalized(String a){return a==null?"":a.replaceAll("[\\s()-]","").toLowerCase(Locale.ROOT);}
    static boolean blocked(Context c,String a){return prefs(c).getStringSet("blocked",Collections.emptySet()).contains(normalized(a));}
    static void block(Context c,String a,boolean on){Set<String> set=new HashSet<>(prefs(c).getStringSet("blocked",Collections.emptySet()));if(on)set.add(normalized(a));else set.remove(normalized(a));prefs(c).edit().putStringSet("blocked",set).apply();}
    static void blockList(Activity a,Runnable refresh){ArrayList<String> list=new ArrayList<>(prefs(a).getStringSet("blocked",Collections.emptySet()));Collections.sort(list);AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("الأرقام المحظورة").setNegativeButton("إغلاق",null);if(list.isEmpty())b.setMessage("لا توجد أرقام محظورة.");else b.setItems(list.toArray(new String[0]),(d,n)->new AlertDialog.Builder(a).setMessage("إلغاء حظر "+list.get(n)+"؟").setNegativeButton("إلغاء",null).setPositiveButton("إلغاء الحظر",(x,w)->{block(a,list.get(n),false);refresh.run();}).show());b.show();}
    static void simPicker(Activity a){
        ArrayList<String> labels=new ArrayList<>();ArrayList<Integer> ids=new ArrayList<>();labels.add("الشريحة الافتراضية للنظام");ids.add(-1);
        if(a.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){a.requestPermissions(new String[]{android.Manifest.permission.READ_PHONE_STATE},16);return;}
        try{List<SubscriptionInfo> infos=a.getSystemService(SubscriptionManager.class).getActiveSubscriptionInfoList();if(infos!=null)for(SubscriptionInfo i:infos){labels.add("SIM "+(i.getSimSlotIndex()+1)+" · "+i.getDisplayName());ids.add(i.getSubscriptionId());}}catch(RuntimeException ignored){}
        int selected=ids.indexOf(prefs(a).getInt("sms_sim",-1));
        new AlertDialog.Builder(a).setTitle("شريحة إرسال SMS وMMS").setSingleChoiceItems(labels.toArray(new String[0]),Math.max(0,selected),(d,n)->{prefs(a).edit().putInt("sms_sim",ids.get(n)).apply();d.dismiss();Toast.makeText(a,"تم حفظ الشريحة",Toast.LENGTH_SHORT).show();}).setNegativeButton("إلغاء",null).show();
    }
    static SharedPreferences schedules(Context c){return c.getSharedPreferences("scheduled_sms",0);}
    static PendingIntent alarmIntent(Context c,String id){return PendingIntent.getBroadcast(c,0,new Intent(c,Scheduled.class).setData(Uri.parse("localmessages://schedule/"+id)).putExtra("id",id),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);}
    static void arm(Context c,String id,long when){c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,alarmIntent(c,id));}
    static void schedule(Activity a,String address,String body){
        if(!Store.isDefault(a)){Toast.makeText(a,"عيّن التطبيق كافتراضي أولًا",Toast.LENGTH_SHORT).show();return;}
        if(address==null||!address.matches("[+]?[0-9]{3,20}")||body==null||body.trim().isEmpty()){Toast.makeText(a,"أدخل رقمًا ونصًا أولًا",Toast.LENGTH_SHORT).show();return;}
        Calendar t=Calendar.getInstance();new DatePickerDialog(a,(v,y,m,d)->{t.set(Calendar.YEAR,y);t.set(Calendar.MONTH,m);t.set(Calendar.DAY_OF_MONTH,d);new TimePickerDialog(a,(clock,h,min)->{t.set(Calendar.HOUR_OF_DAY,h);t.set(Calendar.MINUTE,min);t.set(Calendar.SECOND,0);t.set(Calendar.MILLISECOND,0);
            long when=t.getTimeInMillis();if(when<=System.currentTimeMillis()){Toast.makeText(a,"اختر وقتًا في المستقبل",Toast.LENGTH_SHORT).show();return;}
            new AlertDialog.Builder(a).setTitle("تأكيد جدولة SMS").setMessage("إرسال تلقائي إلى "+address+" في "+java.text.DateFormat.getDateTimeInstance().format(new Date(when))+" تقريبًا. قد يتأخر بسبب النظام وقد تطبق رسوم.").setNegativeButton("إلغاء",null).setPositiveButton("جدولة",(x,w)->{try{String id=UUID.randomUUID().toString();JSONObject j=new JSONObject().put("address",address).put("body",body).put("when",when).put("sub",prefs(a).getInt("sms_sim",-1)).put("status","pending");schedules(a).edit().putString(id,j.toString()).commit();try{arm(a,id,when);}catch(RuntimeException e){schedules(a).edit().remove(id).apply();throw e;}Toast.makeText(a,"تمت الجدولة",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(a,"تعذرت الجدولة",Toast.LENGTH_SHORT).show();}}).show();
        },t.get(Calendar.HOUR_OF_DAY),t.get(Calendar.MINUTE),true).show();},t.get(Calendar.YEAR),t.get(Calendar.MONTH),t.get(Calendar.DAY_OF_MONTH)).show();
    }
    public static class Scheduled extends BroadcastReceiver{
        @Override public void onReceive(Context c,Intent i){
            String id=i.getStringExtra("id");if(id==null)return;
            try{JSONObject j=new JSONObject(schedules(c).getString(id,"{}"));if(!"pending".equals(j.optString("status")))return;
                j.put("status","sending");schedules(c).edit().putString(id,j.toString()).commit();
                try{SendSms.send(c,j.getString("address"),j.getString("body"),j.optInt("sub",-1));j.put("status","submitted");}
                catch(RuntimeException e){j.put("status","failed");}
                schedules(c).edit().putString(id,j.toString()).apply();
            }catch(Exception ignored){}
        }
    }
    public static class Boot extends BroadcastReceiver{
        public void onReceive(Context c,Intent i){if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()))return;
            for(Map.Entry<String,?> e:schedules(c).getAll().entrySet())try{JSONObject j=new JSONObject((String)e.getValue());if("pending".equals(j.optString("status"))){long when=j.optLong("when");if(when>System.currentTimeMillis())arm(c,e.getKey(),when);else{j.put("status","missed");schedules(c).edit().putString(e.getKey(),j.toString()).apply();}}}catch(Exception ignored){}
        }
    }
    static void scheduledList(Activity a){
        ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
        for(Map.Entry<String,?> e:schedules(a).getAll().entrySet())try{JSONObject j=new JSONObject((String)e.getValue());ids.add(e.getKey());String s=j.optString("status");labels.add(j.optString("address")+" · "+java.text.DateFormat.getDateTimeInstance().format(new Date(j.optLong("when")))+"\n"+("pending".equals(s)?"مجدولة": "submitted".equals(s)?"طُلب الإرسال": "missed".equals(s)?"فات موعدها": "sending".equals(s)?"حالة غير مؤكدة":"تعذر الإرسال"));}catch(Exception ignored){}
        AlertDialog.Builder b=new AlertDialog.Builder(a).setTitle("الرسائل المجدولة").setNegativeButton("إغلاق",null);
        if(ids.isEmpty())b.setMessage("لا توجد رسائل مجدولة. استخدم خيار الجدولة في نافذة رسالة جديدة.");else b.setItems(labels.toArray(new String[0]),(d,n)->new AlertDialog.Builder(a).setMessage("إزالة هذه الرسالة من قائمة الجدولة؟ إذا سبق إرسالها فلا يمكن التراجع.").setNegativeButton("إلغاء",null).setPositiveButton("إزالة",(x,w)->{String id=ids.get(n);a.getSystemService(AlarmManager.class).cancel(alarmIntent(a,id));schedules(a).edit().remove(id).apply();}).show());b.show();
    }
    static void backup(Activity a){new AlertDialog.Builder(a).setTitle("نسخة احتياطية SMS").setMessage("يتضمن الملف الرسائل النصية والمحلية، ويُشفّر بكلمة مرور تختارها. لا يشمل MMS أو RCS. احتفظ بكلمة المرور في مكان آمن.").setNegativeButton("إلغاء",null).setPositiveButton("اختيار ملف",(d,w)->a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"messages-backup.json"),31)).show();}
    static void restore(Activity a){new AlertDialog.Builder(a).setTitle("استعادة النسخة").setMessage("استيراد الرسائل المحفوظة فقط، دون إرسالها أو حذف الرسائل الحالية. اختر ملف نسخة موثوقًا من جهازك.").setNegativeButton("إلغاء",null).setPositiveButton("اختيار ملف",(d,w)->a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),32)).show();}
    static String fingerprint(boolean local,String address,String body,long date,int type){return new JSONArray(Arrays.asList(local,address==null?"":address,body==null?"":body,date,type)).toString();}
    static void transfer(Activity a,int request,Uri uri,Runnable refresh){
        EditText password=new EditText(a);password.setHint("كلمة مرور النسخة الاحتياطية");password.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(request==31?"تشفير النسخة":"فك تشفير النسخة").setMessage(request==31?"اختر كلمة مرور لا تقل عن 8 أحرف. لا يمكن استعادة النسخة دونها.":"أدخل كلمة المرور الأصلية. للنسخة القديمة غير المشفرة، اترك الحقل فارغًا.").setView(password).setNegativeButton("إلغاء",null).setPositiveButton("متابعة",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{char[] pass=password.getText().toString().toCharArray();if(request==31&&pass.length<8){password.setError("8 أحرف على الأقل");java.util.Arrays.fill(pass,(char)0);return;}password.setText("");dialog.dismiss();transferWithPassword(a,request,uri,refresh,pass);}));
        dialog.show();
    }
    static byte[] crypt(int mode,byte[] input,char[] password,byte[] salt,byte[] iv)throws Exception{
        javax.crypto.spec.PBEKeySpec spec=new javax.crypto.spec.PBEKeySpec(password,salt,210000,256);
        byte[] key=null;
        try{key=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            javax.crypto.Cipher cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode,new javax.crypto.spec.SecretKeySpec(key,"AES"),new javax.crypto.spec.GCMParameterSpec(128,iv));
            cipher.updateAAD("local-messages-encrypted-v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));return cipher.doFinal(input);
        }finally{spec.clearPassword();if(key!=null)Arrays.fill(key,(byte)0);}
    }
    static byte[] encrypt(byte[] plain,char[] pass)throws Exception{
        byte[] salt=new byte[16],iv=new byte[12];java.security.SecureRandom rng=new java.security.SecureRandom();rng.nextBytes(salt);rng.nextBytes(iv);
        return new JSONObject().put("format","local-messages-encrypted-v1").put("salt",android.util.Base64.encodeToString(salt,2)).put("iv",android.util.Base64.encodeToString(iv,2)).put("data",android.util.Base64.encodeToString(crypt(javax.crypto.Cipher.ENCRYPT_MODE,plain,pass,salt,iv),2)).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    static JSONObject decrypt(JSONObject envelope,char[] pass)throws Exception{
        if(!"local-messages-encrypted-v1".equals(envelope.optString("format")))return envelope;
        if(pass.length==0)throw new IOException("Missing password");
        byte[] salt=android.util.Base64.decode(envelope.getString("salt"),2),iv=android.util.Base64.decode(envelope.getString("iv"),2),data=android.util.Base64.decode(envelope.getString("data"),2);
        if(salt.length!=16||iv.length!=12)throw new IOException("Invalid encrypted file");
        return new JSONObject(new String(crypt(javax.crypto.Cipher.DECRYPT_MODE,data,pass,salt,iv),java.nio.charset.StandardCharsets.UTF_8));
    }
    static void transferWithPassword(Activity a,int request,Uri uri,Runnable refresh,char[] pass){
        if(!Store.isDefault(a)){Arrays.fill(pass,(char)0);Toast.makeText(a,"عيّن التطبيق كافتراضي أولًا",Toast.LENGTH_SHORT).show();return;}
        new Thread(()->{try{
            if(request==31){
                JSONArray records=new JSONArray();try(Store db=new Store(a)){for(Store.Item m:db.list(a,0)){if(!m.local&&m.type!=1&&m.type!=2)continue;records.put(new JSONObject().put("local",m.local).put("address",m.address==null?"":m.address).put("body",m.body==null?"":m.body).put("date",m.date).put("read",m.read).put("type",m.type));}}
                byte[] bytes=new JSONObject().put("format","local-messages-v1").put("messages",records).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException();out.write(encrypt(bytes,pass));}
                a.runOnUiThread(()->Toast.makeText(a,"تم حفظ النسخة الاحتياطية",Toast.LENGTH_LONG).show());
            }else{
                ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=a.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>36*1024*1024)throw new IOException();out.write(b,0,n);}}
                JSONObject json=decrypt(new JSONObject(out.toString("UTF-8")),pass);if(!"local-messages-v1".equals(json.optString("format")))throw new IOException();JSONArray records=json.getJSONArray("messages");if(records.length()>50000)throw new IOException();
                ArrayList<JSONObject> valid=new ArrayList<>();for(int i=0;i<records.length();i++){JSONObject j=records.getJSONObject(i);String body=j.getString("body"),address=j.getString("address");long date=j.getLong("date");int type=j.getInt("type");if(body.length()>100000||address.length()>300||date<0||(!j.getBoolean("local")&&type!=1&&type!=2))throw new IOException();valid.add(j);}
                int count=0;try(Store db=new Store(a)){Set<String> exists=new HashSet<>();for(Store.Item m:db.list(a,0))exists.add(fingerprint(m.local,m.address,m.body,m.date,m.type));
                    for(JSONObject j:valid){boolean local=j.getBoolean("local");String addr=j.getString("address"),body=j.getString("body");long date=j.getLong("date");int type=j.getInt("type");String key=fingerprint(local,addr,body,date,type);if(exists.contains(key))continue;
                        ContentValues v=new ContentValues();v.put("body",body);v.put("date",date);v.put("read",j.getBoolean("read")?1:0);
                        if(local){db.getWritableDatabase().insertOrThrow("local_messages",null,v);}else{v.put("address",addr);v.put("type",type);v.put("seen",1);if(a.getContentResolver().insert(type==1?Telephony.Sms.Inbox.CONTENT_URI:Telephony.Sms.Sent.CONTENT_URI,v)==null)continue;}exists.add(key);count++;
                    }}
                final int added=count;a.runOnUiThread(()->{Toast.makeText(a,"تم استيراد "+added+" رسالة دون إرسال",Toast.LENGTH_LONG).show();refresh.run();});
            }
        }catch(Exception e){a.runOnUiThread(()->{Toast.makeText(a,"تعذرت العملية. تحقق من كلمة المرور والملف",Toast.LENGTH_LONG).show();refresh.run();});}finally{Arrays.fill(pass,(char)0);}}).start();
    }
}
