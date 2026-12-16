package ru.voiceflow;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import org.json.*;
import java.util.*;

/** Owned exclusively by the recognition worker; no concurrent second microphone. */
final class SessionRecorder {
    final SessionStore s;
    private JSONObject j;
    private SessionAudio audio;
    private final Deque<String> sections=new ArrayDeque<>();
    private final Deque<String> history=new ArrayDeque<>();
    private ToneGenerator tone;
    SessionRecorder(Context c){s=new SessionStore(c);}
    boolean active(){return j!=null;}
    String state(){return active()?j.optString("state"):"";}
    void audio(short[] a,int n)throws Exception{if(active()&&"recording".equals(state()))audio.append(a,n);}
    String handle(String raw,double confidence,int threshold)throws Exception{
        SessionRules.Hit h=confidence>=threshold/100.0?SessionRules.parse(raw,s.phrases()):null;
        if(!active()){
            if(h==null||!h.key.equals("start"))return null;
            String url=s.chats().optString(h.arg);
            if(SessionRules.chatUrl(url)==null){signal(false);return "Чат «"+h.arg+"» не привязан";}
            String id=UUID.randomUUID().toString();
            j=new JSONObject().put("id",id).put("created",System.currentTimeMillis()).put("title",h.arg+" · "+SessionStore.date(System.currentTimeMillis())).put("alias",h.arg).put("url",url).put("state","recording").put("body","").put("detail","");
            try{audio=new SessionAudio(s.file(id,".wav"));s.save(j);}catch(Exception e){if(audio!=null)try{audio.close();}catch(Exception ignored){}j=null;throw e;}
            sections.clear();history.clear();signal(true);return "Запись: "+h.arg;
        }
        if(h!=null){
            switch(h.key){
                case "start":signal(false);return "Сессия уже идёт";
                case "title":j.put("title",h.arg);break;
                case "pause":j.put("state","paused");break;
                case "resume":j.put("state","recording");break;
                case "section":sections.clear();sections.push(h.arg);add(SessionRules.heading(1,h.arg),false);break;
                case "subsection":if(sections.isEmpty()||sections.size()>=5){signal(false);return "Сначала создайте раздел (до 5 уровней)";}sections.push(h.arg);add(SessionRules.heading(sections.size(),h.arg),false);break;
                case "endSection":if(!sections.isEmpty()){sections.clear();add(SessionRules.heading(1,"Без раздела"),false);}break;
                case "endSubsection":if(sections.size()>1){sections.pop();add(SessionRules.heading(sections.size(),sections.peek()+" (продолжение)"),false);}else{signal(false);return "Нет открытого подраздела";}break;
                case "undo":if(!history.isEmpty())j.put("body",history.pop());break;
                case "finish":case "send":
                    boolean send=h.key.equals("send");
                    close(send);signal(true);return send?(s.auto()?"Сессия сохранена в очереди":"Сессия сохранена; включите автоотправку"):"Сессия сохранена";
                default:break;
            }
            s.save(j);signal(true);return "paused".equals(state())?"Сессия на паузе":"Запись: "+(sections.isEmpty()?j.optString("title"):sections.peek());
        }
        if("recording".equals(state())&&!raw.trim().isEmpty()){add(raw.trim()+"\n",true);s.save(j);}
        return ""; // suppress ordinary phone commands while dictating, even in pause
    }
    private void add(String x,boolean remember)throws JSONException{String old=j.optString("body");if(old.length()+x.length()>SessionRules.LIMIT)throw new IllegalStateException("Лимит текста сессии (60 000 символов)");if(remember){if(history.size()>=20)history.removeLast();history.push(old);}else history.clear();j.put("body",old+x);}
    void close(boolean send)throws Exception{
        if(j==null)return;
        if(audio!=null){try{audio.close();}finally{audio=null;}}
        j.put("state",send&&!j.optString("body").trim().isEmpty()?"queued":"saved").put("detail",send?"Ожидает отправки":"Сохранено");
        s.save(j);j=null;sections.clear();history.clear();
    }
    void release(){try{close(false);}catch(Exception ignored){}if(tone!=null)tone.release();}
    private void signal(boolean ok){if(!s.beep())return;try{if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_MUSIC,45);tone.startTone(ok?ToneGenerator.TONE_PROP_BEEP:ToneGenerator.TONE_PROP_NACK,90);}catch(Exception ignored){}}
}
