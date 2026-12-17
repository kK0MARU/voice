package ru.voiceflow;

import android.content.*;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

final class SessionStore {
    static final Object LOCK=new Object();
    final Context c;
    final SharedPreferences p;
    final File dir;
    SessionStore(Context context){c=context.getApplicationContext();p=c.getSharedPreferences("voiceflow_sessions",0);dir=new File(c.getFilesDir(),"sessions");dir.mkdirs();}
    static String id(JSONObject j){return j.optString("id");}
    File file(String id,String ext){if(!id.matches("[0-9a-f-]{36}"))throw new IllegalArgumentException("Invalid id");return new File(dir,id+ext);}
    String[] phrases(){String[] a=SessionRules.DEFAULTS.clone();for(int i=0;i<a.length;i++)a[i]=p.getString("simple_phrase_"+SessionRules.KEYS[i],a[i]);return a;}
    void phrases(String[] a){if(!SessionRules.validPhrases(a))throw new IllegalArgumentException("Фразы должны различаться");SharedPreferences.Editor ed=p.edit();for(int i=0;i<a.length;i++)ed.putString("simple_phrase_"+SessionRules.KEYS[i],a[i]);ed.commit();}
    String destination(){
        String normal=SessionRules.chatUrl(p.getString("destination",""));
        if(normal!=null)return normal;
        JSONObject legacy=chats();
        if(legacy.length()==1&&auto())return SessionRules.chatUrl(legacy.optString(legacy.keys().next()));
        return null;
    }
    void bind(String url){
        String normal=SessionRules.chatUrl(url);
        if(normal==null)throw new IllegalArgumentException("Нужен адрес приватного чата https://chatgpt.com/c/…");
        if(!p.edit().putString("destination",normal).putBoolean("auto",true).commit())throw new IllegalStateException("Не удалось сохранить чат");
    }
    void unbind(){p.edit().remove("destination").putBoolean("auto",false).commit();}
    boolean auto(){return p.getBoolean("auto",false);}
    void auto(boolean on){p.edit().putBoolean("auto",on).commit();}
    boolean beep(){return p.getBoolean("beep",true);}
    void beep(boolean on){p.edit().putBoolean("beep",on).apply();}
    String microphone(){return p.getString("mic","");}
    void microphone(String s){p.edit().putString("mic",s).commit();}
    JSONObject chats(){synchronized(LOCK){try{return new JSONObject(p.getString("chats","{}"));}catch(Exception e){return new JSONObject();}}}
    void chat(String alias,String url)throws JSONException{
        alias=Command.normalize(alias);if(alias.isEmpty()||alias.length()>70)throw new IllegalArgumentException("Укажите короткое имя чата");
        String normal=SessionRules.chatUrl(url);if(normal==null)throw new IllegalArgumentException("Нужна приватная ссылка https://chatgpt.com/c/…, не /share/");
        synchronized(LOCK){JSONObject all=chats();all.put(alias,normal);if(!p.edit().putString("chats",all.toString()).commit())throw new IllegalStateException("Не сохранено");}
    }
    void removeChat(String alias){synchronized(LOCK){JSONObject all=chats();all.remove(alias);p.edit().putString("chats",all.toString()).commit();}}
    JSONObject get(String id){synchronized(LOCK){try{return new JSONObject(new String(new AtomicFile(file(id,".json")).readFully(),StandardCharsets.UTF_8));}catch(Exception e){return null;}}}
    void save(JSONObject j)throws IOException{
        synchronized(LOCK){AtomicFile f=new AtomicFile(file(id(j),".json"));FileOutputStream o=null;try{o=f.startWrite();o.write(j.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(o);}catch(IOException|RuntimeException e){if(o!=null)f.failWrite(o);throw e;}}
    }
    List<JSONObject> all(){synchronized(LOCK){List<JSONObject> out=new ArrayList<>();File[] fs=dir.listFiles((d,n)->n.endsWith(".json")||n.endsWith(".json.bak"));if(fs!=null){Set<String> seen=new HashSet<>();for(File f:fs){String id=f.getName().split("\\.")[0];if(seen.add(id)){JSONObject j=get(id);if(j!=null)out.add(j);}}}out.sort(Comparator.comparingLong(j->-j.optLong("created")));return out;}}
    JSONObject queued(){List<JSONObject> xs=all();for(int i=xs.size()-1;i>=0;i--)if("queued".equals(xs.get(i).optString("state")))return xs.get(i);return null;}
    void state(String id,String state,String detail)throws IOException,JSONException{synchronized(LOCK){JSONObject j=get(id);if(j==null)throw new IOException("Сессия не найдена");j.put("state",state).put("detail",detail);save(j);}}
    boolean queue(String id)throws Exception{synchronized(LOCK){JSONObject j=get(id);if(j==null||!Arrays.asList("saved","queued","error").contains(j.optString("state"))||j.optString("body").trim().isEmpty())return false;if(SessionRules.chatUrl(j.optString("url"))==null){String url=destination();if(url==null)return false;j.put("url",url).put("alias","ChatGPT");}j.put("state","queued").put("detail","Ожидает отправки");save(j);return true;}}
    void recover(){for(JSONObject j:all()){try{String s=j.optString("state");if("recording".equals(s)||"paused".equals(s)){SessionAudio.repair(file(id(j),".wav"));state(id(j),"saved","Восстановлено после остановки");}else if("sending".equals(s))state(id(j),"uncertain","Проверьте чат: отправка могла состояться");}catch(Exception ignored){}}}
    void delete(String id){synchronized(LOCK){new AtomicFile(file(id,".json")).delete();file(id,".wav").delete();}}
    static String date(long t){return new SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.getDefault()).format(new Date(t));}
    static String prompt(JSONObject j){return "Выполни все перечисленные ниже задачи по очереди. Это голосовая расшифровка; учитывай возможные ошибки распознавания. Если что-то принципиально неясно, уточни.\n\n"+j.optString("body").trim()+"\n\nVoiceFlow · ID "+id(j);}
}
