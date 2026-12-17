package ru.voiceflow;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.text.SimpleDateFormat;
import java.util.*;

public final class VoiceService extends Service {
    static final String STOP="ru.voiceflow.STOP";
    static volatile VoiceService current;
    static volatile String status="Прослушивание выключено";
    static volatile boolean listening=false;
    static volatile String heard="";
    static volatile String routed="Не активен";
    static volatile String sessionStatus="";
    static volatile boolean sessionActive, taskActive;
    static volatile int micLevel;
    private final java.util.concurrent.ConcurrentLinkedQueue<String> sessionCommands=new java.util.concurrent.ConcurrentLinkedQueue<>();
    static boolean sessionControl(String key){VoiceService v=current;if(v==null||!listening)return false;v.sessionCommands.add(key);return true;}
    private volatile boolean running;
    private volatile AudioRecord recorder;
    private Thread worker;
    private PowerManager.WakeLock wake;
    private Store store;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Command.Cooldown cooldown=new Command.Cooldown();
    @Override public IBinder onBind(Intent i) {return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId) {
        if(i!=null&&STOP.equals(i.getAction())) { new Store(this).wanted(false); shutdown(); return START_NOT_STICKY; }
        if(running) return START_NOT_STICKY;
        if(DirectVoiceService.current!=null){status="Выключите эксперимент прямой диктовки";stopSelf();return START_NOT_STICKY;}
        store=new Store(this); current=this; listening=false; heard=""; sessionActive=false;taskActive=false;sessionStatus="";status="Загрузка модели…";
        try {
            Notification n=Notifications.ongoing(this,status);
            if(Build.VERSION.SDK_INT>=30) startForeground(Notifications.SERVICE_ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(Notifications.SERVICE_ID,n);
            store.wanted(true);
            if(store.keepAwake()) {wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VoiceFlow:recognition");wake.setReferenceCounted(false);wake.acquire();}
            running=true; worker=new Thread(this::recognize,"voiceflow-audio");worker.start();
        } catch(Exception e) {fail(e);}
        return START_NOT_STICKY;
    }
    private void recognize() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        AudioRecord ar=null;
        SessionRecorder sessions=new SessionRecorder(this);
        AudioManager am=getSystemService(AudioManager.class); boolean communication=false;
        try {
            if(!ModelFiles.ready(this)){publish("Подготовка встроенной русской модели…");ModelFiles.installBundled(this);}
            if(!running)return;
        }catch(Exception|LinkageError e){main.post(()->{if(running)fail(e);});return;}
        try(Model model=new Model(ModelFiles.model(this).getAbsolutePath()); Recognizer rec=new Recognizer(model,16000f)) {
            rec.setWords(true);
            if(!running) return;
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0) throw new IllegalStateException("Микрофон не поддерживает 16 кГц");
            AudioDeviceInfo preferred=Microphones.find(am,sessions.s.microphone());
            if(Microphones.bt(preferred)&&Build.VERSION.SDK_INT>=31){communication=Microphones.communication(am,preferred);if(!communication)throw new IllegalStateException("Bluetooth-микрофон недоступен для связи");}
            ar=new AudioRecord(communication?MediaRecorder.AudioSource.VOICE_COMMUNICATION:MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,6400));
            recorder=ar;
            if(ar.getState()!=AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Не удалось открыть микрофон");
            if(preferred!=null&&!ar.setPreferredDevice(preferred))throw new IllegalStateException("Не удалось выбрать микрофон");
            if(!running) return;
            ar.startRecording();
            if(ar.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("Запись не запустилась");
            if(!running || current!=this) return;
            publish("Проверяю микрофон…");
            short[] buffer=new short[1600];
            long check=0,routeDeadline=SystemClock.elapsedRealtime()+4000;boolean routeReady=false;
            while(running) {
                int count=ar.read(buffer,0,buffer.length);
                if(!running) break;
                if(count<0) throw new IllegalStateException("Микрофон: код ошибки "+count);
                if(count==0) {Thread.sleep(20);continue;}
                long now=SystemClock.elapsedRealtime();
                if(!routeReady || now>=check){
                    AudioDeviceInfo actual=ar.getRoutedDevice();
                    routeReady=Microphones.matches(preferred,actual);
                    routed=actual==null?"Не определён":Microphones.label(actual);
                    if(!routeReady && now>routeDeadline)throw new IllegalStateException("Выбранный микрофон не используется. Фактически: "+routed);
                    check=now+1000;
                }
                if(!routeReady)continue;
                if(!listening){listening=true;publish("Слушаю голосовые команды");}
                long energy=0;for(int k=0;k<count;k++){long v=buffer[k];energy+=v*v;}
                double rms=Math.sqrt((double)energy/count);
                micLevel=(int)Math.max(0,Math.min(100,(20*Math.log10(Math.max(1,rms)/32768.0)+65)*100/65));
                String manual;
                while((manual=sessionCommands.poll())!=null){
                    // Finalize any pending utterance before a button closes its task.
                    if(sessions.taskOpen()&&("end".equals(manual)||"stop".equals(manual)))handle(rec.getFinalResult(),sessions);
                    rec.reset();
                    sessionResult(sessions,sessions.command(manual));
                }
                sessions.audio(buffer,count);
                if(rec.acceptWaveForm(buffer,count)) handle(rec.getResult(),sessions);
            }
        } catch(Exception | LinkageError e) {if(running) main.post(()->{if(running)fail(e);});}
        finally { sessions.release();sessionActive=false;taskActive=false;micLevel=0;routed="Не активен"; recorder=null; if(ar!=null) {try{ar.stop();}catch(Exception ignored){} ar.release();} if(communication&&Build.VERSION.SDK_INT>=31)am.clearCommunicationDevice(); }
    }
    private void handle(String json,SessionRecorder sessions) throws Exception {
        JSONObject j=new JSONObject(json); String text=j.optString("text","");
        if(text.isEmpty()) return;
        if(current==this&&running)heard=text;
        JSONArray words=j.optJSONArray("result");
        double sum=0; int n=words==null?0:words.length();for(int k=0;k<n;k++)sum+=words.getJSONObject(k).optDouble("conf",0);
        double confidence=n==0?0:sum/n;
        String session=sessions.handle(text,confidence);
        if(session!=null){if(!session.isEmpty())sessionResult(sessions,session);return;}
        if(confidence<store.threshold()/100.0)return;
        Command c=Command.match(store.commands(),text);
        if(c==null||!cooldown.allow(c.id,SystemClock.elapsedRealtime())) return;
        main.post(()->{
            if(!running||current!=this) return;
            Command live=Command.match(store.commands(),text); if(live==null||!live.id.equals(c.id))return;
            String result;
            try {result=Actions.run(this,live.action,false);}
            catch(Exception e) {result="Ошибка: "+message(e);}
            String time=new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date());
            store.last(time+" · "+live.name+"\n"+result); publish("Слушаю · "+result);
        });
    }
    private void sessionResult(SessionRecorder r,String result){
        sessionActive=r.active();taskActive=r.taskOpen();sessionStatus=result;publish(result);
        if(!r.active())main.post(()->{if(ControlService.current!=null)ControlService.current.kickChat();});
    }
    private void publish(String s) {
        main.post(()->{if(current!=this||!running)return; status=s; getSystemService(NotificationManager.class).notify(Notifications.SERVICE_ID,Notifications.ongoing(this,s));});
    }
    private static String message(Throwable t) {return t.getMessage()==null?t.getClass().getSimpleName():t.getMessage();}
    private void fail(Throwable e) {
        status="Ошибка: "+message(e); listening=false;
        if(store!=null)store.last(status);
        Notifications.event(this,Notifications.ERROR_ID,"VoiceFlow остановлен",status,Notifications.main(this));
        shutdown();
    }
    private void shutdown() {
        running=false; listening=false;
        AudioRecord ar=recorder; if(ar!=null) try{ar.stop();}catch(Exception ignored){}
        if(wake!=null&&wake.isHeld())wake.release();
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
    }
    @Override public void onDestroy() {
        running=false; AudioRecord ar=recorder;if(ar!=null)try{ar.stop();}catch(Exception ignored){}
        if(wake!=null&&wake.isHeld())wake.release();
        if(current==this) {current=null;listening=false;heard="";if(!status.startsWith("Ошибка:"))status="Прослушивание выключено";}
        super.onDestroy();
    }
}

