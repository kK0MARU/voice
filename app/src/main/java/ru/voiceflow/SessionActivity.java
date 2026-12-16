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
    private LinearLayout root,history,bindings;
    private TextView status,micStatus;
    private final Handler h=new Handler(Looper.getMainLooper());
    private String exportId;
    private MediaPlayer player;
    private int shown=30;
    private String lastList="";
    private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,1500);}};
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
    private Button btn(String t,Runnable r){Button b=new Button(this);b.setAllCaps(false);b.setText(t);b.setTextColor(INK);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff334354));b.setOnClickListener(v->r.run());return b;}
    private LinearLayout card(String title){LinearLayout l=col();android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(CARD);d.setCornerRadius(dp(18));l.setBackground(d);l.setPadding(dp(16),dp(14),dp(16),dp(14));add(root,l,12);add(l,text(title,20,INK),0);return l;}
    private void build(){
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(BG);root=col();root.setPadding(dp(18),dp(18),dp(18),dp(24));sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());if(Build.VERSION.SDK_INT>=35)v.setPadding(dp(18)+in.left,dp(18)+in.top,dp(18)+in.right,dp(24)+in.bottom);return i;});
        add(root,btn("‹ Голосовые команды",this::finish),0);
        add(root,text("Голосовые сессии",29,INK),10);
        LinearLayout rec=card("Запись");
        status=text("",17,ACCENT);add(rec,status,8);
        micStatus=text("",14,MUTED);add(rec,micStatus,5);
        add(rec,btn("Выбрать микрофон",this::chooseMic),8);
        Switch beep=new Switch(this);beep.setText("Звуковые сигналы команд");beep.setChecked(s.beep());beep.setOnCheckedChangeListener((b,on)->s.beep(on));add(rec,beep,5);
        add(rec,btn("Управляющие фразы",this::editPhrases),6);
        add(rec,text("Включите прослушивание на главном экране. Произносите команды отдельно от диктовки, с короткой паузой до и после. Во время сессии обычные команды телефона отключены.",14,MUTED),7);
        LinearLayout chats=card("Чаты ChatGPT");
        add(chats,text("В Chrome войдите в свой аккаунт. Скопируйте приватный адрес нужного чата из адресной строки (не ссылку «Поделиться»), затем задайте голосовое имя.",14,MUTED),5);
        add(chats,btn("Открыть ChatGPT в Chrome",()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/")).setPackage(ChatDispatch.CHROME));}catch(Exception e){toast("Установите Google Chrome");}}),8);
        add(chats,btn("Привязать чат",()->editChat(null)),4);
        bindings=col();add(chats,bindings,3);
        LinearLayout delivery=card("Автоматическая отправка");
        Switch auto=new Switch(this);auto.setText("Разрешить автоматически отправлять сессии");auto.setChecked(s.auto());add(delivery,auto,6);
        auto.setOnCheckedChangeListener((b,on)->{
            if(!on){s.auto(false);kick();return;}
            if(s.auto())return;
            new AlertDialog.Builder(this).setTitle("Разрешить отправку?").setMessage("По команде «завершить и отправить» расшифровка автоматически попадёт в выбранный приватный чат. VoiceFlow будет управлять Chrome только для таких заданий. Аудио остаётся на телефоне. Экран должен быть разблокирован.").setNegativeButton("Отмена",(d,w)->auto.setChecked(false)).setOnCancelListener(d->auto.setChecked(false)).setPositiveButton("Разрешить",(d,w)->{s.auto(true);kick();}).show();
        });
        add(delivery,btn("Специальные возможности Android",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),6);
        add(delivery,text("При блокировке, отсутствии сети или отключённой автоотправке запись ждёт в очереди. Если адрес или кнопка не подтверждены, приложение остановит отправку; неоднозначный результат не повторяется автоматически.",14,MUTED),6);
        add(root,text("История",23,INK),18);
        history=col();add(root,history,4);
        add(root,btn("Создать тестовый черновик",this::testDraft),8);
        add(root,btn("Обновить / проверить очередь",()->{lastList="";refresh();kick();}),4);
        drawChats();refresh();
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
        String[] names={"Начать сессию + имя чата","Название + текст","Раздел + название","Подраздел + название","Закрыть раздел","Закрыть подраздел","Пауза","Продолжить","Отменить диктовку","Сохранить без отправки","Завершить и отправить"};
        for(int i=0;i<a.length;i++){add(f,text(names[i],14,MUTED),7);EditText e=new EditText(this);e.setSingleLine(true);e.setText(a[i]);fields[i]=e;add(f,e,0);}
        ScrollView sc=new ScrollView(this);sc.addView(f);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Голосовые фразы").setView(sc).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).setNeutralButton("По умолчанию",null).create();d.show();
        d.getButton(-3).setOnClickListener(v->{for(int i=0;i<fields.length;i++)fields[i].setText(SessionRules.DEFAULTS[i]);});
        d.getButton(-1).setOnClickListener(v->{for(int i=0;i<a.length;i++)a[i]=fields[i].getText().toString().trim();try{s.phrases(a);d.dismiss();toast("Фразы сохранены");}catch(Exception e){toast(e.getMessage());}});
    }
    private void drawChats(){
        bindings.removeAllViews();JSONObject all=s.chats();Iterator<String> it=all.keys();while(it.hasNext()){String a=it.next();add(bindings,btn(a+" · изменить",()->editChat(a)),3);}
    }
    private void editChat(String existing){
        LinearLayout f=col();f.setPadding(dp(16),dp(8),dp(16),dp(8));
        EditText name=new EditText(this),url=new EditText(this);name.setSingleLine(true);name.setHint("Имя: дано / проект / учёба");url.setHint("https://chatgpt.com/c/…");url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);if(existing!=null){name.setText(existing);name.setEnabled(false);url.setText(s.chats().optString(existing));}
        add(f,name,0);add(f,url,8);
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(existing==null?"Привязать чат":"Изменить ссылку").setView(f).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null);
        if(existing!=null)b.setNeutralButton("Удалить",(d,w)->{s.removeChat(existing);drawChats();});
        AlertDialog d=b.create();d.show();d.getButton(-1).setOnClickListener(v->{try{s.chat(name.getText().toString(),url.getText().toString());drawChats();d.dismiss();}catch(Exception e){url.setError(e.getMessage());}});
    }
    private void testDraft(){
        JSONObject all=s.chats();List<String> names=new ArrayList<>();all.keys().forEachRemaining(names::add);
        if(names.isEmpty()){toast("Сначала привяжите чат");return;}
        new AlertDialog.Builder(this).setTitle("Тестовый черновик — выбрать чат").setItems(names.toArray(new String[0]),(d,w)->{
            try{String alias=names.get(w);JSONObject j=new JSONObject().put("id",UUID.randomUUID().toString()).put("created",System.currentTimeMillis()).put("title","Тест VoiceFlow").put("alias",alias).put("url",all.optString(alias)).put("body","Это тест голосовой интеграции. Ответь: VoiceFlow работает.").put("state","saved").put("detail","Не отправлен");s.save(j);lastList="";refresh();}catch(Exception e){toast(e.getMessage());}
        }).show();
    }
    private void refresh(){
        if(status==null)return;
        status.setText(VoiceService.listening?(VoiceService.sessionStatus.isEmpty()?"Готово: «"+s.phrases()[0]+" …»":VoiceService.sessionStatus):"Прослушивание не запущено");
        micStatus.setText("Фактический вход: "+VoiceService.routed+"\nВыбран: "+(s.microphone().isEmpty()?"автоматически":s.microphone().split("\\|",-1)[1])+"\nСпецдоступ: "+(ControlService.current==null?"выключен":"включён"));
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
            add(f,btn("Поставить в очередь отправки",()->{if(!saveBody(id,body.getText().toString()))return;new AlertDialog.Builder(this).setTitle("Отправить в "+j.optString("alias")+"?").setMessage(j.optString("url")).setNegativeButton("Отмена",null).setPositiveButton("В очередь",(x,w)->{try{if(!s.queue(id))throw new IllegalStateException("Нет текста или чата");d.dismiss();lastList="";refresh();kick();}catch(Exception e){toast(e.getMessage());}}).show();}),4);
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
