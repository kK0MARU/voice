package ru.voiceflow;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class NativeAudioService extends Service {
    static final String OFF="ru.voiceflow.native.OFF";
    static volatile NativeAudioService current;
    static volatile String status="Слушатель выключен",route="—",heard="—";
    static volatile boolean ready,active,task;
    static volatile int level;
    static volatile long samples;
    static volatile int count;
    private volatile boolean running;
    private volatile AudioRecord ar;
    private final ConcurrentLinkedQueue<String> commands=new ConcurrentLinkedQueue<>();
    private final Handler main=new Handler(Looper.getMainLooper());
    private NativeCaptureStore store;
    private PowerManager.WakeLock wake;
    private final NativeCapturePlan plan=new NativeCapturePlan();
    private JSONObject job;
    private SessionAudio wav;
    private boolean requestDelivery;
    private String endReason="Запись сохранена";
    static void command(String key){NativeAudioService s=current;if(s!=null&&ready)s.commands.offer(key);}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&OFF.equals(i.getAction())){halt();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        current=this;store=new NativeCaptureStore(this);ready=active=task=false;samples=0;count=0;heard="—";route="—";
        try{
            Notifications.channels(this);
            startForeground(37,notification("Подготовка команд"),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            if(store.title().isEmpty())throw new IllegalStateException("Укажите название чата");
            if(store.pending())throw new IllegalStateException("Сначала обработайте предыдущую запись");
            running=true;
            new Thread(this::work,"voiceflow-native-audio").start();
        }catch(Exception e){publish("Ошибка: "+e.getMessage());halt();stopSelf();}
        return START_NOT_STICKY;
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,370,new Intent(this,NativeAudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,371,new Intent(this,NativeAudioService.class).setAction(OFF),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"listen").setSmallIcon(R.drawable.ic_voice).setContentTitle("VoiceFlow · один микрофон")
            .setContentText(s).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(new Notification.Action.Builder(null,"Выключить",stop).build()).build();
    }
    private void publish(String s){
        status=s;store.status(s);
        main.post(()->{if(current==this&&running)getSystemService(NotificationManager.class).notify(37,notification(s));});
    }
    private void work(){
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
        AudioRecord local=null;AudioManager am=getSystemService(AudioManager.class);boolean communication=false;
        try{
            if(!ModelFiles.ready(this)){publish("Подготовка модели команд…");ModelFiles.installBundled(this);}
            if(!running)return;
            JSONArray grammar=new JSONArray();for(String p:DirectRules.PHRASES)grammar.put(p);
            try(Model model=new Model(ModelFiles.model(this).getAbsolutePath());Recognizer rec=new Recognizer(model,16000f,grammar.toString())){
                rec.setWords(true);
                int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(min<=0)throw new IllegalStateException("Вход не поддерживает 16 кГц");
                AudioDeviceInfo preferred=Microphones.find(am,store.microphone());
                if(Microphones.bt(preferred)&&Build.VERSION.SDK_INT>=31){
                    communication=Microphones.communication(am,preferred);
                    if(!communication)throw new IllegalStateException("Bluetooth-вход недоступен");
                }
                local=new AudioRecord(communication?MediaRecorder.AudioSource.VOICE_COMMUNICATION:MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(6400,min*2));
                ar=local;
                if(local.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Микрофон не открыт");
                if(preferred!=null&&!local.setPreferredDevice(preferred))throw new IllegalStateException("Не удалось выбрать микрофон");
                local.startRecording();if(local.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Запись не запустилась");
                short[] b=new short[1600];long check=0,deadline=SystemClock.elapsedRealtime()+4500,lastAt=0;String last="";
                while(running){
                    int n=local.read(b,0,b.length);if(!running)break;
                    if(n<0)throw new IOExceptionLike("Микрофон: "+n);if(n==0){Thread.sleep(20);continue;}
                    long now=SystemClock.elapsedRealtime();
                    if(now>=check||!ready){
                        AudioDeviceInfo d=local.getRoutedDevice();route=d==null?"Маршрут Android неизвестен":Microphones.label(d);
                        boolean matches=Microphones.matches(preferred,d);
                        if(!matches&&now>deadline)throw new IOExceptionLike("Отключён выбранный микрофон: "+route);
                        if(!matches)continue;
                        if(Build.VERSION.SDK_INT>=29){AudioRecordingConfiguration c=local.getActiveRecordingConfiguration();if(c!=null&&c.isClientSilenced())throw new IOExceptionLike("Android заглушил запись; выключите другие приложения с микрофоном");}
                        check=now+800;
                        if(!ready){ready=true;publish("Готово · скажите «запуск»");}
                    }
                    long sum=0;for(int k=0;k<n;k++){long v=b[k];sum+=v*v;}
                    level=(int)Math.max(0,Math.min(100,(20*Math.log10(Math.max(1,Math.sqrt((double)sum/n))/32768.0)+65)*100/65));
                    if(plan.active){
                        int take=(int)Math.min(n,NativeCapturePlan.MAX_SAMPLES-plan.samples);
                        if(take>0){wav.append(b,take);plan.samples+=take;samples=plan.samples;}
                        if(plan.samples>=NativeCapturePlan.MAX_SAMPLES){
                            plan.apply("stop");requestDelivery=false;endReason="Лимит 5:50. Аудио сохранено, нажмите «Отправить сохранённое».";running=false;break;
                        }
                    }
                    String manual;while(running&&(manual=commands.poll())!=null){rec.reset();apply(manual);last=manual;lastAt=now;}
                    if(!running)break;
                    if(rec.acceptWaveForm(b,n)){
                        JSONObject j=new JSONObject(rec.getResult());String t=j.optString("text","");
                        JSONArray words=j.optJSONArray("result");double total=0;int len=words==null?0:words.length();
                        for(int k=0;k<len;k++)total+=words.getJSONObject(k).optDouble("conf",0);
                        double conf=len==0?0:total/len;String key=DirectRules.command(t,conf);
                        if(key==null)continue;heard=t+" ("+Math.round(conf*100)+"%)";
                        if(key.equals(last)&&now-lastAt<1300)continue;
                        last=key;lastAt=now;apply(key);
                    }
                }
            }
        }catch(Exception|LinkageError e){endReason="Запись остановлена: "+e.getMessage();publish(endReason);requestDelivery=false;}
        finally{
            ready=active=task=false;level=0;running=false;ar=null;
            if(local!=null){try{local.stop();}catch(Exception ignored){}local.release();}
            if(communication&&Build.VERSION.SDK_INT>=31)am.clearCommunicationDevice();
            if(wake!=null&&wake.isHeld())wake.release();
            finishRecording();
            main.post(()->{stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();NativeControlService s=NativeControlService.current;if(s!=null)s.kick();});
        }
    }
    private void apply(String key)throws Exception{
        if(!plan.apply(key))return;
        if("launch".equals(key)){
            job=store.create();wav=new SessionAudio(store.audio(job.getString("id")));samples=0;count=0;
            wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"VoiceFlow:audio-session");wake.acquire(360000L);
            publish("Запись идёт · скажите «начало»");
        }else if("begin".equals(key))publish("Задача "+(plan.tasks.size()+1)+" · говорите");
        else if("end".equals(key))publish("Задача записана · «начало» или «стоп»");
        else if("stop".equals(key)){requestDelivery=true;endReason="Готовлю аудиофайл для ChatGPT";publish(endReason);running=false;}
        active=plan.active;task=plan.open;count=plan.tasks.size();
        if(job!=null){job.put("marks",plan.marks()).put("samples",plan.samples);store.save(job);}
        try{getSystemService(Vibrator.class).vibrate(VibrationEffect.createOneShot("stop".equals(key)?180:45,VibrationEffect.DEFAULT_AMPLITUDE));}catch(Exception ignored){}
    }
    private void finishRecording(){
        if(job==null){if(!status.startsWith("Запись остановлена")&&!status.startsWith("Ошибка"))publish("Слушатель выключен");return;}
        String id=job.optString("id");
        try{
            if(plan.active)plan.apply("stop");
            if(wav!=null){wav.close();wav=null;}
            job.put("marks",plan.marks()).put("samples",plan.samples).put("state","saved").put("detail",endReason);
            store.save(job);
            if(requestDelivery&&plan.samples>=16000){
                store.publish(job);
                store.state(id,"queued","WAV сохранён · открываю нужный чат");
            }else store.state(id,"saved",endReason);
        }catch(Exception e){try{store.state(id,"saved","Аудио сохранено; ошибка подготовки: "+e.getMessage());}catch(Exception ignored){}}
        job=null;
    }
    private void halt(){running=false;ready=false;AudioRecord r=ar;if(r!=null)try{r.stop();}catch(Exception ignored){}}
    @Override public void onDestroy(){halt();if(current==this)current=null;super.onDestroy();}
    private static final class IOExceptionLike extends Exception{IOExceptionLike(String s){super(s);}}
}
