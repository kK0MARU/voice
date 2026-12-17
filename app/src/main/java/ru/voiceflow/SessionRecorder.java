package ru.voiceflow;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import org.json.*;
import java.util.*;

/** Used only by the recognition worker, both voice and button commands. */
final class SessionRecorder {
    final SessionStore s;
    private final SessionFlow flow=new SessionFlow();
    private JSONObject j;
    private SessionAudio audio;
    private ToneGenerator tone;
    SessionRecorder(Context c){s=new SessionStore(c);}
    boolean active(){return flow.active();}
    boolean taskOpen(){return flow.taskOpen();}
    void audio(short[] a,int n)throws Exception{if(active()&&audio!=null)audio.append(a,n);}
    String handle(String raw,double confidence)throws Exception{
        String key=SessionRules.parse(raw,s.phrases());
        if(SessionRules.acceptCommand(key,confidence)){
            if(active()||"launch".equals(key))return command(key);
        }
        if(!active())return null;
        if(flow.dictate(raw))persist();
        return ""; // Ignore phone actions throughout the session.
    }
    String command(String key)throws Exception{
        if("launch".equals(key)){
            if(active())return reject("Запись уже идёт");
            String url=s.destination();
            String id=UUID.randomUUID().toString();
            j=new JSONObject().put("id",id).put("created",System.currentTimeMillis())
                .put("title","Запись "+SessionStore.date(System.currentTimeMillis())).put("alias","ChatGPT")
                .put("url",url==null?"":url).put("state","recording").put("body","")
                .put("task_count",0).put("detail","Ожидание начала задачи");
            try{audio=new SessionAudio(s.file(id,".wav"));s.save(j);}
            catch(Exception e){if(audio!=null)try{audio.close();}catch(Exception ignored){}audio=null;j=null;throw e;}
            flow.launch();signal(true);
            return "Запись идёт · скажите «"+s.phrases()[1]+"»";
        }
        if(!active())return reject("Сначала скажите «"+s.phrases()[0]+"»");
        switch(key){
            case "begin":
                if(!flow.begin())return reject("Задача уже записывается");
                persist();signal(true);return "Задача "+flow.currentNumber()+" · диктуйте";
            case "end":
                if(!flow.end())return reject("Нет открытой задачи");
                persist();signal(true);return "Задач: "+flow.count()+" · скажите «"+s.phrases()[1]+"» или «"+s.phrases()[3]+"»";
            case "stop":
                boolean hasTarget=SessionRules.chatUrl(j.optString("url"))!=null;
                int count=flow.count();
                close(true);signal(true);
                if(count==0)return "Запись сохранена · нет задач для отправки";
                if(!hasTarget)return "Запись сохранена · привяжите чат в настройках";
                return "Задач: "+count+" · поставлены в очередь ChatGPT";
            default:return reject("Неизвестная команда");
        }
    }
    private String reject(String message){signal(false);return message;}
    private void persist()throws Exception{
        j.put("body",flow.numberedBody()).put("task_count",flow.count()).put("task_open",flow.taskOpen())
            .put("detail",flow.taskOpen()?"Записывается задача "+flow.currentNumber():"Ожидание следующей задачи");
        s.save(j);
    }
    void close(boolean send)throws Exception{
        if(j==null)return;
        flow.stop();String body=flow.numberedBody();
        boolean queued=send&&!body.trim().isEmpty()&&SessionRules.chatUrl(j.optString("url"))!=null;
        j.put("body",body).put("task_count",flow.count()).put("task_open",false)
            .put("state",queued?"queued":"saved").put("detail",queued?"Ожидает отправки":body.isEmpty()?"Нет распознанных задач":"Сохранено локально");
        // Persist even if finalizing the WAV fails; never lose recognized tasks.
        try{if(audio!=null)audio.close();}finally{audio=null;s.save(j);j=null;}
    }
    void release(){try{close(false);}catch(Exception ignored){}if(tone!=null)tone.release();}
    private void signal(boolean ok){if(!s.beep())return;try{if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_MUSIC,60);tone.startTone(ok?ToneGenerator.TONE_PROP_BEEP:ToneGenerator.TONE_PROP_NACK,120);}catch(Exception ignored){}}
}
