package ru.voiceflow;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public final class SessionActivity extends Activity {
    private static final int EXPORT_WAV=601,EXPORT_TEXT=602;
    private static final int BG=0xff10151c, CARD=0xff1d2834, INK=0xfff0f5f8, MUTED=0xffaebfcd, ACCENT=0xff8ce0cb;
    private SessionStore s;
    private LinearLayout root,history;
    private TextView status,micStatus,recognized,targetLabel,accessLabel,phraseGuide;
    private Button listenButton,launchButton,beginButton,endButton,stopButton;
    private ProgressBar micMeter;
    private static final int LISTEN_PERMISSIONS=603;
    private final Handler h=new Handler(Looper.getMainLooper());
    private String exportId;
    private MediaPlayer player;
    private int shown=30;
    private String lastList="";
    private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,700);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);s=new SessionStore(this);if(b!=null)exportId=b.getString("export");build();
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("export",exportId);}
    @Override protected void onResume(){super.onResume();refresh();h.removeCallbacks(tick);h.post(tick);}
    @Override protected void onPause(){h.removeCallbacks(tick);super.onPause();}
    @Override protected void onDestroy(){stopPlayer();super.onDestroy();}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String t,int size,int color){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);return v;}
    private void add(LinearLayout p,View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);p.addView(v,lp);}
    private Button btn(String t,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(t);b.setTextColor(INK);b.setMinHeight(dp(48));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff334354));b.setOnClickListener(v->r.run());return b;}
    private Button primary(String t,Runnable r){Button b=btn(t,r);b.setTextColor(BG);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ACCENT));return b;}
    private void pair(LinearLayout p,Button a,Button b){LinearLayout row=new LinearLayout(this);LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.rightMargin=dp(4);row.addView(a,left);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));add(p,row,4);}
    private void control(String key){if(!VoiceService.sessionControl(key))toast("Сначала включите прослушивание");}

    private LinearLayout card(String title){LinearLayout l=col();android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(CARD);d.setCornerRadius(dp(18));l.setBackground(d);l.setPadding(dp(16),dp(14),dp(16),dp(14));add(root,l,12);add(l,text(title,20,INK),0);return l;}
    private void build(){
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(BG);root=col();root.setPadding(dp(18),dp(18),dp(18),dp(24));sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());if(Build.VERSION.SDK_INT>=35)v.setPadding(dp(18)+in.left,dp(18)+in.top,dp(18)+in.right,dp(24)+in.bottom);return i;});
        add(root,text("VoiceFlow 2.2",14,ACCENT),0);
        add(root,btn("Тест прямой диктовки ChatGPT",()->startActivity(new Intent(this,DirectActivity.class))),3);
        add(root,text("Запись задач",30,INK),5);
        LinearLayout rec=card("Голосовое управление");
        status=text("",19,ACCENT);add(rec,status,8);
        listenButton=primary("Включить прослушивание",this::toggleListening);add(rec,listenButton,8);
        phraseGuide=text("",14,MUTED);add(rec,phraseGuide,8);
        launchButton=btn("Запуск",()->control("launch"));beginButton=btn("Начало",()->control("begin"));
        endButton=btn("Конец",()->control("end"));stopButton=primary("Стоп → ChatGPT",()->control("stop"));
        pair(rec,launchButton,beginButton);pair(rec,endButton,stopButton);
        add(rec,text("Можно говорить команды или нажимать эти кнопки. Дождитесь сигнала после каждой команды.",14,MUTED),7);
        micStatus=text("",14,MUTED);add(rec,micStatus,10);
        micMeter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);micMeter.setMax(100);add(rec,micMeter,0);
        recognized=text("",14,INK);add(rec,recognized,5);
        LinearLayout chat=card("Куда отправлять");
        targetLabel=text("",15,INK);add(chat,targetLabel,6);
        add(chat,btn("Указать нужный чат",this::bindChat),8);
        add(chat,btn("Открыть ChatGPT в Chrome",()->{try{String url=s.destination();startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url==null?"https://chatgpt.com/":url)).setPackage(ChatDispatch.CHROME));}catch(Exception e){toast("Установите Google Chrome");}}),3);
        accessLabel=text("",14,MUTED);add(chat,accessLabel,6);
        add(chat,btn("Включить специальный доступ",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),4);
        add(chat,btn("Проверить отправку одним сообщением",this::testSend),4);
        add(chat,text("«Стоп» отправляет все задачи одним сообщением. Если экран заблокирован, отправка начнётся после разблокировки.",13,MUTED),6);
        LinearLayout settings=card("Настройки");
        add(settings,btn("Выбрать микрофон",this::chooseMic),4);
        add(settings,btn("Изменить 4 голосовые команды",this::editPhrases),3);
        Switch beep=new Switch(this);beep.setText("Звуковые сигналы");beep.setChecked(s.beep());beep.setOnCheckedChangeListener((b,on)->s.beep(on));add(settings,beep,5);
        add(settings,btn("Обычные команды · настройки телефона",()->startActivity(new Intent(this,MainActivity.class))),4);
        add(root,text("История",23,INK),18);
        history=col();add(root,history,4);
        refresh();
    }
    private void toggleListening(){
        if(DirectVoiceService.current!=null){toast("Сначала выключите тест прямой диктовки");return;}
        if(VoiceService.current!=null){
            if(VoiceService.sessionActive){toast("Сначала завершите запись командой «Стоп»");return;}
            new Store(this).wanted(false);stopService(new Intent(this,VoiceService.class));return;
        }
        if(!ModelFiles.ready(this)&&!ModelFiles.bundled(this)){
            toast("Русская модель отсутствует; импортируйте ZIP в обычных настройках");
            startActivity(new Intent(this,MainActivity.class));return;
        }
        List<String> needed=new ArrayList<>();
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)needed.add(android.Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)needed.add(android.Manifest.permission.POST_NOTIFICATIONS);
        if(Build.VERSION.SDK_INT>=31&&!s.microphone().isEmpty()&&checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=android.content.pm.PackageManager.PERMISSION_GRANTED)needed.add(android.Manifest.permission.BLUETOOTH_CONNECT);
        if(!needed.isEmpty()){requestPermissions(needed.toArray(new String[0]),LISTEN_PERMISSIONS);return;}
        startListening();
    }
    private void startListening(){
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){toast("Разрешите микрофон");return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){toast("Разрешите уведомления в настройках");return;}
        try{startForegroundService(new Intent(this,VoiceService.class));getSystemService(NotificationManager.class).cancel(Notifications.BOOT_ID);}catch(Exception e){toast("Не удалось запустить: "+e.getMessage());}
    }
    @Override public void onRequestPermissionsResult(int code,String[] perms,int[] results){super.onRequestPermissionsResult(code,perms,results);if(code==LISTEN_PERMISSIONS)startListening();}
    private void bindChat(){
        if(VoiceService.sessionActive){toast("Сначала завершите текущую запись");return;}
        EditText url=new EditText(this);url.setHint("https://chatgpt.com/c/…");url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);url.setText(s.destination()==null?"":s.destination());
        LinearLayout form=col();form.setPadding(dp(16),dp(8),dp(16),dp(8));
        add(form,text("Войдите в ChatGPT через Chrome. Откройте нужный чат, скопируйте его URL из адресной строки (не «Поделиться») и вставьте сюда. После «Стоп» текст автоматически отправится в этот чат.",14,MUTED),0);add(form,url,8);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Один чат для записи").setView(form).setNegativeButton("Отмена",null).setNeutralButton("Отключить",(x,w)->{s.unbind();refresh();kick();}).setPositiveButton("Сохранить и разрешить отправку",null).create();d.show();
        d.getButton(-1).setOnClickListener(v->{try{s.bind(url.getText().toString());refresh();d.dismiss();kick();}catch(Exception e){url.setError(e.getMessage());}});
    }
    private void testSend(){
        String target=s.destination();if(target==null){toast("Сначала укажите чат");return;}
        if(ControlService.current==null){toast("Включите специальный доступ VoiceFlow");return;}
        if(VoiceService.sessionActive){toast("Сначала завершите текущую запись");return;}
        new AlertDialog.Builder(this).setTitle("Отправить тест в выбранный чат?").setMessage("Текст: Тест VoiceFlow. Ответь словом «Работает».").setNegativeButton("Отмена",null).setPositiveButton("Отправить",(d,w)->{
            try{JSONObject j=new JSONObject().put("id",UUID.randomUUID().toString()).put("created",System.currentTimeMillis()).put("title","Проверка отправки").put("alias","ChatGPT").put("url",target).put("body","Тест VoiceFlow. Ответь словом «Работает».").put("state","queued").put("detail","Ожидает отправки");s.save(j);refresh();kick();}catch(Exception e){toast("Ошибка: "+e.getMessage());}
        }).show();
    }
    private void chooseMic(){
        AudioManager am=getSystemService(AudioManager.class);List<String> labels=new ArrayList<>(),keys=new ArrayList<>();
        labels.add("Автоматический выбор Android");keys.add("");
        for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS)){labels.add(Microphones.label(d));keys.add(Microphones.key(d));}
        int selected=keys.indexOf(s.microphone());
        new AlertDialog.Builder(this).setTitle("Источник звука").setSingleChoiceItems(labels.toArray(new String[0]),selected,(d,w)->{s.microphone(keys.get(w));d.dismiss();toast("Сохранено. Перезапустите прослушивание, чтобы применить");refresh();}).setNegativeButton("Отмена",null).show();
    }
    private void editPhrases(){
        LinearLayout f=col();f.setPadding(dp(16),dp(10),dp(16),dp(12));String[] a=s.phrases();EditText[] fields=new EditText[a.length];
        String[] names={"Запуск всей записи","Начало задачи","Конец задачи","Стоп и отправка"};
        for(int i=0;i<a.length;i++){add(f,text(names[i],14,MUTED),7);EditText e=new EditText(this);e.setSingleLine(true);e.setText(a[i]);fields[i]=e;add(f,e,0);}
        ScrollView sc=new ScrollView(this);sc.addView(f);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Голосовые фразы").setView(sc).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).setNeutralButton("По умолчанию",null).create();d.show();
        d.getButton(-3).setOnClickListener(v->{for(int i=0;i<fields.length;i++)fields[i].setText(SessionRules.DEFAULTS[i]);});
        d.getButton(-1).setOnClickListener(v->{for(int i=0;i<a.length;i++)a[i]=fields[i].getText().toString().trim();try{s.phrases(a);d.dismiss();toast("Фразы сохранены");}catch(Exception e){toast(e.getMessage());}});
    }
    private void refresh(){
        if(status==null)return;
        boolean listening=VoiceService.listening, active=VoiceService.sessionActive, task=VoiceService.taskActive;
        String[] commands=s.phrases();
        status.setText(listening?(VoiceService.sessionStatus.isEmpty()?"Готово · скажите «"+commands[0]+"»":VoiceService.sessionStatus):VoiceService.status);
        listenButton.setText(VoiceService.current!=null?(listening?"Выключить прослушивание":"Подготовка…"):"Включить прослушивание");
        listenButton.setEnabled(!active);
        launchButton.setEnabled(listening&&!active);beginButton.setEnabled(listening&&active&&!task);endButton.setEnabled(listening&&active&&task);stopButton.setEnabled(listening&&active);
        phraseGuide.setText("«"+commands[0]+"» → «"+commands[1]+"» → «"+commands[2]+"» → повтор → «"+commands[3]+"»");
        micStatus.setText("Микрофон: "+VoiceService.routed);micMeter.setProgress(VoiceService.micLevel);
        recognized.setText(listening?(VoiceService.heard.isEmpty()?"Пока ничего не распознано":"Услышано: "+VoiceService.heard):"Микрофон не слушает");
        targetLabel.setText(s.destination()==null?"Чат не привязан · запись сохранится локально":s.destination());
        accessLabel.setText(ControlService.current==null?"Необходим специальный доступ для автоотправки":"Специальный доступ включён");
        List<JSONObject> all=s.all();String signature="";for(JSONObject j:all)signature+=SessionStore.id(j)+j.optString("state")+j.optString("detail")+j.optString("title")+";";
        if(signature.equals(lastList)&&history.getChildCount()>0)return;lastList=signature;history.removeAllViews();
        if(all.isEmpty()){add(history,text("Записей пока нет",15,MUTED),6);return;}
        for(JSONObject j:all.subList(0,Math.min(shown,all.size()))){
            String st=j.optString("state");add(history,btn(j.optString("title")+"\n"+stateLabel(st)+" · "+j.optString("alias"),()->detail(SessionStore.id(j))),3);
        }
        if(all.size()>shown)add(history,btn("Показать ещё",()->{shown+=30;lastList="";refresh();}),5);
    }
    private static String stateLabel(String st){switch(st){case "recording":return "Записывается";case "paused":return "Пауза";case "queued":return "В очереди";case "sending":return "Отправляется";case "sent":return "Отправлено";case "uncertain":return "Проверьте чат";case "error":return "Ошибка отправки";default:return "Черновик";}}
    private void detail(String id){
        JSONObject j=s.get(id);if(j==null)return;String st=j.optString("state");
        if(st.equals("recording")||st.equals("paused")||st.equals("sending")){toast("Сессия ещё выполняется");return;}
        LinearLayout f=col();f.setPadding(dp(16),dp(8),dp(16),dp(12));add(f,text(stateLabel(st)+" · "+j.optString("detail"),14,ACCENT),0);add(f,text(j.optString("url"),12,MUTED),4);
        EditText body=new EditText(this);body.setMinLines(4);body.setMaxLines(12);body.setText(j.optString("body"));body.setEnabled(st.equals("saved")||st.equals("error"));body.setGravity(Gravity.TOP);add(f,body,8);
        ScrollView sc=new ScrollView(this);sc.addView(f);AlertDialog d=new AlertDialog.Builder(this).setTitle(j.optString("title")).setView(sc).setNegativeButton("Закрыть",null).create();
        if(s.file(id,".wav").exists()){add(f,btn("Прослушать оригинал / остановить",()->play(id)),8);add(f,btn("Экспорт WAV",()->export(id,true)),3);}
        add(f,btn("Экспорт текста Markdown",()->export(id,false)),3);
        if(st.equals("saved")||st.equals("error")){
            add(f,btn("Сохранить изменения",()->{if(saveBody(id,body.getText().toString())){d.dismiss();refresh();}}),5);
            add(f,btn("Поставить в очередь отправки",()->{if(!saveBody(id,body.getText().toString()))return;new AlertDialog.Builder(this).setTitle("Отправить в ChatGPT?").setMessage(SessionRules.chatUrl(j.optString("url"))!=null?j.optString("url"):s.destination()==null?"Сначала укажите чат":s.destination()).setNegativeButton("Отмена",null).setPositiveButton("В очередь",(x,w)->{try{if(!s.queue(id))throw new IllegalStateException("Нет текста или чата");d.dismiss();lastList="";refresh();kick();}catch(Exception e){toast(e.getMessage());}}).show();}),4);
        }
        if(st.equals("queued"))add(f,btn("Отменить отправку",()->{try{if("queued".equals(s.get(id).optString("state")))s.state(id,"saved","Очередь отменена");d.dismiss();kick();refresh();}catch(Exception e){toast(e.getMessage());}}),4);
        if(st.equals("uncertain")){add(f,btn("Подтвердить: сообщение уже в чате",()->{try{s.state(id,"sent","Подтверждено пользователем");d.dismiss();refresh();}catch(Exception e){toast(e.getMessage());}}),4);add(f,btn("После проверки вернуть в черновик",()->new AlertDialog.Builder(this).setTitle("Сообщения точно нет в чате?").setMessage("Если оно уже опубликовано, повторная отправка создаст дубликат.").setNegativeButton("Отмена",null).setPositiveButton("Нет сообщения",(x,w)->{try{s.state(id,"saved","Возвращено после ручной проверки");d.dismiss();refresh();}catch(Exception e){toast(e.getMessage());}}).show()),4);}
        if(!st.equals("queued"))add(f,btn("Удалить сессию и аудио",()->new AlertDialog.Builder(this).setTitle("Удалить без восстановления?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(x,w)->{stopPlayer();s.delete(id);d.dismiss();refresh();}).show()),8);
        d.show();
    }
    private boolean saveBody(String id,String body){try{if(body.length()>SessionRules.LIMIT)throw new IllegalArgumentException("Лимит 60 000 символов");JSONObject j=s.get(id);if(j==null||!Arrays.asList("saved","error").contains(j.optString("state")))throw new IllegalStateException("Состояние изменилось");j.put("body",body);s.save(j);return true;}catch(Exception e){toast(e.getMessage());return false;}}
    private void play(String id){if(player!=null){stopPlayer();return;}try{player=new MediaPlayer();player.setDataSource(s.file(id,".wav").getAbsolutePath());player.setOnCompletionListener(p->stopPlayer());player.setOnPreparedListener(MediaPlayer::start);player.prepareAsync();}catch(Exception e){stopPlayer();toast("Не удалось воспроизвести запись");}}
    private void stopPlayer(){if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}}
    private void export(String id,boolean wav){exportId=id;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(wav?"audio/wav":"text/markdown").putExtra(Intent.EXTRA_TITLE,"VoiceFlow-"+id.substring(0,8)+(wav?".wav":".md"));startActivityForResult(i,wav?EXPORT_WAV:EXPORT_TEXT);}
    @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null||exportId==null)return;String id=exportId;Uri uri=data.getData();boolean wav=code==EXPORT_WAV;if(!wav&&code!=EXPORT_TEXT)return;new Thread(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException();if(wav){try(InputStream in=new FileInputStream(s.file(id,".wav"))){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}}else{JSONObject j=s.get(id);out.write(SessionStore.prompt(j).getBytes(java.nio.charset.StandardCharsets.UTF_8));}runOnUiThread(()->toast("Файл сохранён"));}catch(Exception e){runOnUiThread(()->toast("Ошибка экспорта"));}}).start();}
    private void kick(){if(ControlService.current!=null)ControlService.current.kickChat();}
    private void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
}
