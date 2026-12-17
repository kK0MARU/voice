package ru.voiceflow;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import org.json.*;
import org.vosk.Model;
import org.vosk.Recognizer;

/** Command-only recognition. The separate Chrome microphone records the actual dictation. */
public final class DirectVoiceService extends Service {
    static final String STOP="ru.voiceflow.direct.STOP";
    static volatile DirectVoiceService current;
    static volatile boolean listening,silenced,everSilenced,dictating;
    static volatile int peakDuringDictation;
    static volatile int level;
    static volatile String status="Выключено",heard="",route="";
    private volatile boolean running;
    private volatile AudioRecord recorder;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Thread worker;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){shutdown();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        current=this;status="Загрузка локального распознавателя команд";heard="";level=0;silenced=false;everSilenced=false;dictating=false;peakDuringDictation=0;listening=false;
        try{
            Notifications.channels(this);
            PendingIntent stop=PendingIntent.getService(this,310,new Intent(this,DirectVoiceService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            PendingIntent open=PendingIntent.getActivity(this,311,new Intent(this,DirectActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n=new Notification.Builder(this,"listen").setSmallIcon(R.drawable.ic_voice).setContentTitle("VoiceFlow · диктовка GPT").setContentText("Слушаю только управляющие команды").setContentIntent(open).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(new Notification.Action.Builder(null,"Выключить",stop).build()).build();
            if(Build.VERSION.SDK_INT>=30)startForeground(31,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);else startForeground(31,n);
            if(VoiceService.current!=null)throw new IllegalStateException("Сначала выключите обычное прослушивание");
            ControlService c=ControlService.require();c.startDirect();
            running=true;worker=new Thread(this::recognize,"voiceflow-direct-commands");worker.start();
        }catch(Exception e){status="Ошибка: "+e.getMessage();shutdown();}
        return START_NOT_STICKY;
    }
    private void recognize(){
        AudioRecord ar=null;
        try{
            if(!ModelFiles.ready(this))ModelFiles.installBundled(this);
            if(!running)return;
            JSONArray grammar=new JSONArray();for(String p:DirectRules.PHRASES)grammar.put(p);
            try(Model model=new Model(ModelFiles.model(this).getAbsolutePath());Recognizer rec=new Recognizer(model,16000f,grammar.toString())){
                rec.setWords(true);
                int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(min<=0)throw new IllegalStateException("Микрофон не поддерживает 16 кГц");
                AudioRecord.Builder b=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(Math.max(6400,min*2));
                if(Build.VERSION.SDK_INT>=30)b.setPrivacySensitive(false);
                ar=b.build();recorder=ar;
                if(ar.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Не удалось открыть микрофон");
                if(!running)return;
                ar.startRecording();if(ar.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Запись не запустилась");
                listening=true;status="Слушаю четыре команды";short[] audio=new short[1600];long nextCheck=0;
                String lastKey="";long lastAt=0;
                while(running){
                    int n=ar.read(audio,0,audio.length);if(!running)break;
                    if(n<0)throw new IllegalStateException("Микрофон: "+n);if(n==0){Thread.sleep(20);continue;}
                    long now=SystemClock.elapsedRealtime();
                    if(now>=nextCheck){
                        AudioDeviceInfo d=ar.getRoutedDevice();route=d==null?"Android (маршрут неизвестен)":Microphones.label(d);
                        if(Build.VERSION.SDK_INT>=29){AudioRecordingConfiguration cfg=ar.getActiveRecordingConfiguration();silenced=cfg!=null&&cfg.isClientSilenced();}
                        nextCheck=now+400;
                    }
                    long sum=0;for(int k=0;k<n;k++){long v=audio[k];sum+=v*v;}
                    double rms=Math.sqrt((double)sum/n);level=(int)Math.max(0,Math.min(100,(20*Math.log10(Math.max(1,rms)/32768.0)+65)*100/65));
                    if(dictating){if(silenced)everSilenced=true;else peakDuringDictation=Math.max(peakDuringDictation,level);}
                    if(silenced)continue;
                    if(rec.acceptWaveForm(audio,n)){
                        JSONObject j=new JSONObject(rec.getResult());String t=j.optString("text","");if(t.isEmpty())continue;
                        JSONArray words=j.optJSONArray("result");double total=0;int count=words==null?0:words.length();
                        for(int k=0;k<count;k++)total+=words.getJSONObject(k).optDouble("conf",0);
                        double conf=count==0?0:total/count;
                        String key=DirectRules.command(t,conf);
                        if(!t.contains("[unk]"))heard=t+" ("+Math.round(conf*100)+"%)";
                        if(key==null||(key.equals(lastKey)&&now-lastAt<1500))continue;
                        lastKey=key;lastAt=now;
                        main.post(()->{if(running&&ControlService.current!=null)ControlService.current.directCommand(key,t);});
                    }
                }
            }
        }catch(Exception|LinkageError e){if(running){status="Ошибка: "+e.getMessage();main.post(this::shutdown);}}
        finally{recorder=null;if(ar!=null){try{ar.stop();}catch(Exception ignored){}ar.release();}listening=false;silenced=false;level=0;}
    }
    private void shutdown(){running=false;AudioRecord ar=recorder;if(ar!=null)try{ar.stop();}catch(Exception ignored){}stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onDestroy(){running=false;AudioRecord ar=recorder;if(ar!=null)try{ar.stop();}catch(Exception ignored){}if(ControlService.current!=null)ControlService.current.endDirect();if(current==this)current=null;listening=false;if(!status.startsWith("Ошибка:"))status="Выключено";super.onDestroy();}
}
