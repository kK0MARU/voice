package ru.voiceflow;

import android.content.*;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class NativeCaptureStore {
    private static final Object LOCK=new Object();
    final Context ctx;
    final android.content.SharedPreferences prefs;
    final File dir;
    NativeCaptureStore(Context c){
        ctx=c.getApplicationContext();prefs=ctx.getSharedPreferences("native_capture",0);
        dir=new File(ctx.getFilesDir(),"native_recordings");dir.mkdirs();
    }
    String title(){return prefs.getString("chat_title","").trim();}
    String microphone(){return prefs.getString("mic","");}
    String latest(){return prefs.getString("latest","");}
    String status(){return prefs.getString("status","Готово к настройке");}
    void status(String s){prefs.edit().putString("status",s).apply();}
    static String filename(String id){return "VF-"+id.replace("-","").substring(0,10)+".wav";}
    File audio(String id){return new File(dir,checked(id)+".wav");}
    private File meta(String id){return new File(dir,checked(id)+".json");}
    private static String checked(String id){if(!id.matches("[0-9a-f-]{36}"))throw new IllegalArgumentException("Invalid id");return id;}
    JSONObject get(String id){
        if(id==null||!id.matches("[0-9a-f-]{36}"))return null;
        synchronized(LOCK){try{
            byte[] data=new AtomicFile(meta(id)).readFully();
            return new JSONObject(new String(data,StandardCharsets.UTF_8));
        }catch(Exception e){return null;}}
    }
    JSONObject create()throws Exception{
        String id=UUID.randomUUID().toString();
        JSONObject j=new JSONObject().put("id",id).put("title",title()).put("state","recording")
            .put("filename",filename(id)).put("marks","").put("created",System.currentTimeMillis())
            .put("detail","Запись началась");
        save(j);prefs.edit().putString("latest",id).commit();return j;
    }
    void save(JSONObject j)throws Exception{
        synchronized(LOCK){
            AtomicFile f=new AtomicFile(meta(j.getString("id")));FileOutputStream stream=f.startWrite();
            try{stream.write(j.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(stream);}
            catch(Exception e){f.failWrite(stream);throw e;}
        }
    }
    void state(String id,String state,String detail)throws Exception{
        synchronized(LOCK){JSONObject j=get(id);if(j==null)throw new IOException("Запись не найдена");
            j.put("state",state).put("detail",detail);save(j);status(detail);}
        try{ctx.getContentResolver().notifyChange(android.provider.DocumentsContract.buildChildDocumentsUri(ctx.getPackageName()+".recordings","voiceflow-root"),null);}catch(Exception ignored){}
    }
    JSONObject queued(){
        JSONObject j=get(latest());return j!=null&&"queued".equals(j.optString("state"))?j:null;
    }
    boolean pending(){
        JSONObject j=get(latest());if(j==null)return false;
        return !Arrays.asList("sent","dismissed").contains(j.optString("state"));
    }
    void recover(){
        JSONObject j=get(latest());if(j==null)return;
        String id=j.optString("id"),state=j.optString("state");
        try{
            if("recording".equals(state)){SessionAudio.repair(audio(id));state(id,"saved","Запись прервана. WAV восстановлен; проверьте перед отправкой.");}
            else if("sending".equals(state))state(id,"uncertain","Отправка могла состояться. Проверьте чат; повтор автоматически запрещён.");
        }catch(Exception ignored){}
    }
    /** Publish only after authorization to send this recording; private master is retained. */
    void publish(JSONObject j)throws Exception{
        String id=j.getString("id");File src=audio(id);
        if(src.length()<=44)throw new IOException("Пустая аудиозапись");
        String old=j.optString("export_uri");
        if(!old.isEmpty()){
            try(InputStream in=ctx.getContentResolver().openInputStream(Uri.parse(old))){
                if(in!=null&&in.read()>=0)return;
            }catch(Exception ignored){}
        }
        ContentValues cv=new ContentValues();
        cv.put(MediaStore.Downloads.DISPLAY_NAME,j.getString("filename"));
        cv.put(MediaStore.Downloads.MIME_TYPE,"audio/wav");
        cv.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/VoiceFlow");
        cv.put(MediaStore.Downloads.IS_PENDING,1);
        Uri uri=ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cv);
        if(uri==null)throw new IOException("Не удалось создать WAV в Загрузках");
        try{
            try(InputStream in=new FileInputStream(src);OutputStream out=ctx.getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new IOException("Нет доступа к файлу");
                byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
            cv.clear();cv.put(MediaStore.Downloads.IS_PENDING,0);
            if(ctx.getContentResolver().update(uri,cv,null,null)!=1)throw new IOException("Не удалось открыть WAV для выбора");
            j.put("export_uri",uri.toString());save(j);
        }catch(Exception e){ctx.getContentResolver().delete(uri,null,null);throw e;}
    }
    List<JSONObject> history(){
        ArrayList<JSONObject> a=new ArrayList<>();File[] fs=dir.listFiles();
        if(fs!=null)for(File f:fs){String n=f.getName();if(n.matches("[0-9a-f-]{36}\\.json")){JSONObject j=get(n.substring(0,36));if(j!=null)a.add(j);}}
        a.sort((x,y)->Long.compare(y.optLong("created"),x.optLong("created")));return a;
    }
}
