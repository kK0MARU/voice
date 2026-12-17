package ru.voiceflow;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;

public final class NativeAudioActivity extends Activity {
    private static final int BG=0xff10151c,CARD=0xff1d2834,INK=0xfff0f5f8,MUTED=0xffaebfcd,ACCENT=0xff8ce0cb;
    private static final int PERM=750;
    private NativeCaptureStore store;
    private TextView title,status,diag,access,last;
    private Button start,retry,dismiss;
    private final Handler h=new Handler(Looper.getMainLooper());
    private boolean preparing;
    private MediaPlayer player;
    private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,700);}};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);store=new NativeCaptureStore(this);
        if(NativeAudioService.current==null&&(NativeControlService.current==null||!NativeControlService.current.busy()))store.recover();
        build();
    }
    @Override protected void onResume(){super.onResume();h.removeCallbacks(tick);h.post(tick);}
    @Override protected void onPause(){h.removeCallbacks(tick);stopPlayer();super.onPause();}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int c){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(c);return v;}
    private void add(LinearLayout p,View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);p.addView(v,lp);}
    private Button button(String s,boolean primary,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setMinHeight(dp(48));b.setTextColor(primary?BG:INK);b.setBackgroundTintList(ColorStateList.valueOf(primary?ACCENT:0xff334354));b.setOnClickListener(v->action.run());return b;}
    private LinearLayout card(LinearLayout root,String heading){LinearLayout l=col();android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(CARD);d.setCornerRadius(dp(18));l.setBackground(d);l.setPadding(dp(16),dp(14),dp(16),dp(14));add(root,l,12);add(l,text(heading,20,INK),0);return l;}
    private void build(){
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(BG);
        LinearLayout root=col();root.setPadding(dp(18),dp(18),dp(18),dp(22));sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());if(Build.VERSION.SDK_INT>=35)v.setPadding(dp(18)+in.left,dp(18)+in.top,dp(18)+in.right,dp(22)+in.bottom);return i;});
        add(root,text("VoiceFlow 3.1 · Native Audio",14,ACCENT),0);
        add(root,text("Голосовые задачи",29,INK),5);
        add(root,text("Один микрофон. Оригинальный WAV отправляется в приложение ChatGPT. Это тест автоматизации нативного интерфейса.",15,MUTED),7);
        LinearLayout setup=card(root,"Выбранный чат");
        title=text("",16,INK);add(setup,title,7);
        add(setup,button("Указать точное название чата",false,this::bind),6);
        add(setup,button("Проверить открытие чата",true,this::testChat),4);
        add(setup,button("Остановить автоматизацию",false,()->{NativeControlService s=NativeControlService.current;if(s!=null)s.cancelByUser();}),3);
        add(setup,button("Выбрать микрофон",false,this::chooseMic),3);
        access=text("",14,MUTED);add(setup,access,6);
        add(setup,button("Включить спецдоступ VoiceFlow Native",false,()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),4);
        LinearLayout run=card(root,"Запись");
        status=text("",18,ACCENT);add(run,status,7);start=button("Включить прослушивание",true,this::toggle);add(run,start,8);
        add(run,text("Запуск → Начало → говорите → Конец → повтор → Стоп. Произносите команды отдельно с короткой паузой. Вибрация подтверждает команду.",15,INK),8);
        add(run,text("Для теста максимум 5:50. Аудио между командами тоже остаётся в записи; ChatGPT получает метки задач. Для отправки экран должен быть разблокирован.",14,MUTED),5);
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.HORIZONTAL);
        for(String[] pair:new String[][]{{"Запуск","launch"},{"Начало","begin"},{"Конец","end"},{"Стоп","stop"}}){
            Button b=button(pair[0],false,()->NativeAudioService.command(pair[1]));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);controls.addView(b,lp);}
        add(run,controls,5);
        LinearLayout records=card(root,"Последняя запись");
        last=text("",14,INK);add(records,last,7);
        retry=button("Отправить сохранённое",true,this::retry);add(records,retry,6);
        dismiss=button("Закрыть запись без отправки",false,this::dismiss);add(records,dismiss,4);
        add(records,button("История и прослушивание",false,this::history),4);
        LinearLayout diagnostic=card(root,"Диагностика");
        diag=text("",13,MUTED);diag.setTextIsSelectable(true);add(diagnostic,diag,6);
        add(diagnostic,button("Копировать диагностику",false,()->{getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("VoiceFlow Native",diag.getText()));toast("Скопировано");}),5);
        refresh();
    }
    private boolean lockedConfig(){return NativeAudioService.current!=null||store.pending()||preparing||NativeControlService.current!=null&&NativeControlService.current.busy();}
    private void testChat(){
        if(NativeAudioService.current!=null||preparing){toast("Сначала выключите прослушивание");return;}
        if(store.title().isEmpty()){bind();return;}
        NativeControlService s=NativeControlService.current;
        if(s==null){toast("Включите специальный доступ VoiceFlow Native");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}
        try{s.testOpen(store.title());}catch(Exception e){toast(e.getMessage());}
    }
    private void bind(){
        if(lockedConfig()){toast("Сначала завершите текущую запись");return;}
        EditText e=new EditText(this);e.setSingleLine(true);e.setText(store.title());e.setHint("Точное название из истории ChatGPT");
        LinearLayout form=col();form.setPadding(dp(18),dp(8),dp(18),dp(8));
        add(form,text("Название должно быть уникальным. Переименуйте нужный чат в ChatGPT, если есть дубликаты.",14,MUTED),0);add(form,e,6);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Название чата").setView(form).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();d.show();
        d.getButton(-1).setOnClickListener(v->{String s=e.getText().toString().trim();if(s.isEmpty()||s.length()>150){e.setError("Введите короткое уникальное название");return;}store.prefs.edit().putString("chat_title",s).commit();d.dismiss();refresh();});
    }
    private void chooseMic(){
        if(lockedConfig()){toast("Сначала завершите запись");return;}
        ArrayList<String> labels=new ArrayList<>(),keys=new ArrayList<>();labels.add("Автоматически (Android)");keys.add("");
        try{for(AudioDeviceInfo d:getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS)){labels.add(Microphones.label(d));keys.add(Microphones.key(d));}}
        catch(Exception e){toast("Не удалось получить аудиовходы: "+e.getMessage());}
        int selected=Math.max(0,keys.indexOf(store.microphone()));
        new AlertDialog.Builder(this).setTitle("Микрофон").setSingleChoiceItems(labels.toArray(new String[0]),selected,(d,i)->{store.prefs.edit().putString("mic",keys.get(i)).commit();d.dismiss();refresh();}).setNegativeButton("Отмена",null).show();
    }
    private void toggle(){
        if(NativeAudioService.current!=null){stopService(new Intent(this,NativeAudioService.class));return;}
        if(store.pending()||NativeControlService.current!=null&&NativeControlService.current.busy()){toast("Сначала завершите текущую отправку или тест");return;}
        if(store.title().isEmpty()){bind();return;}
        if(NativeControlService.current==null){toast("Сначала включите специальный доступ");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}
        if(getPackageManager().getLaunchIntentForPackage(NativeControlService.CHAT)==null){toast("Установите ChatGPT");return;}
        List<String> needed=new ArrayList<>();
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if(Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.BLUETOOTH_CONNECT);
        if(!needed.isEmpty()){requestPermissions(needed.toArray(new String[0]),PERM);return;}
        run();
    }
    private void run(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){toast("Разрешите микрофон");return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){toast("Разрешите уведомления");return;}
        try{startForegroundService(new Intent(this,NativeAudioService.class));}catch(Exception e){toast("Не удалось запустить: "+e.getMessage());}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] r){super.onRequestPermissionsResult(code,p,r);if(code==PERM)run();}
    private void retry(){
        if(preparing||NativeAudioService.current!=null)return;
        JSONObject j=store.get(store.latest());if(j==null)return;
        String state=j.optString("state");
        if("sent".equals(state)||"sending".equals(state)||"queued".equals(state)||"dismissed".equals(state))return;
        if(NativeControlService.current==null){toast("Включите специальный доступ");return;}
        new AlertDialog.Builder(this).setTitle("Отправить запись?")
            .setMessage(("uncertain".equals(state)?"Предыдущая отправка могла состояться. Сначала убедитесь, что её нет в чате.\n\n":"")+"Чат: "+j.optString("title")+"\nБудет отправлен оригинальный WAV и поручение для ChatGPT. Если есть черновик, очистите его самостоятельно.")
            .setNegativeButton("Отмена",null).setPositiveButton("Отправить",(d,i)->{
                preparing=true;new Thread(()->{
                    try{store.publish(j);store.state(j.getString("id"),"queued","Аудио готово к отправке");h.post(()->{NativeControlService s=NativeControlService.current;if(s!=null)s.kick();});}
                    catch(Exception ex){store.status("Ошибка: "+ex.getMessage());}
                    finally{h.post(()->{preparing=false;refresh();});}
                },"voiceflow-export").start();
            }).show();
    }
    private void dismiss(){
        if(preparing||NativeAudioService.current!=null||NativeControlService.current!=null&&NativeControlService.current.busy())return;
        JSONObject j=store.get(store.latest());if(j==null)return;
        new AlertDialog.Builder(this).setTitle("Закрыть запись?").setMessage("Аудиофайл останется в истории. Автоматическая отправка отключится.")
            .setNegativeButton("Отмена",null).setPositiveButton("Закрыть",(d,w)->{try{store.state(j.optString("id"),"dismissed","Запись сохранена без отправки");refresh();}catch(Exception ex){toast(ex.getMessage());}}).show();
    }
    private void history(){
        List<JSONObject> entries=store.history();if(entries.isEmpty()){toast("История пока пуста");return;}
        String[] names=new String[entries.size()];for(int i=0;i<names.length;i++){JSONObject j=entries.get(i);names[i]=j.optString("filename")+"\n"+j.optString("detail");}
        new AlertDialog.Builder(this).setTitle("Записи (нажмите для прослушивания)").setItems(names,(d,i)->{
            if(NativeAudioService.current!=null){toast("Сначала выключите микрофон");return;}
            stopPlayer();try{player=new MediaPlayer();player.setDataSource(store.audio(entries.get(i).optString("id")).getAbsolutePath());player.setOnCompletionListener(mp->stopPlayer());player.prepare();player.start();
                new AlertDialog.Builder(this).setTitle("Воспроизведение").setMessage(names[i]).setPositiveButton("Остановить",(x,w)->stopPlayer()).setOnCancelListener(x->stopPlayer()).show();
            }catch(Exception e){stopPlayer();toast("Не удалось открыть: "+e.getMessage());}
        }).setNegativeButton("Закрыть",null).show();
    }
    private void stopPlayer(){if(player!=null){player.release();player=null;}}
    private void refresh(){
        if(title==null)return;
        title.setText(store.title().isEmpty()?"Чат не выбран":store.title());
        access.setText(NativeControlService.current==null?"Спецдоступ: выключен":"Спецдоступ: включён");
        boolean mic=NativeAudioService.current!=null,busy=NativeControlService.current!=null&&NativeControlService.current.busy();
        start.setText(mic?"Выключить прослушивание":"Включить прослушивание");start.setEnabled(!preparing&&!busy&&(mic||!store.pending()));
        status.setText(mic?NativeAudioService.status:store.status());
        JSONObject j=store.get(store.latest());String state=j==null?"":j.optString("state");
        last.setText(j==null?"Нет записи":j.optString("filename")+"\n"+j.optString("detail")+"\n"+j.optString("marks"));
        retry.setEnabled(!mic&&!busy&&!preparing&&j!=null&&Arrays.asList("saved","error","uncertain").contains(state));
        dismiss.setEnabled(!mic&&!busy&&!preparing&&store.pending());
        diag.setText("Микрофон: "+NativeAudioService.route+"\nУровень: "+NativeAudioService.level+"%\nКоманда: "+NativeAudioService.heard+
            "\nВремя: "+NativeCapturePlan.time(NativeAudioService.samples)+"\nЗадач: "+NativeAudioService.count+
            "\nДоставка: "+store.status()+"\nЭкран: "+store.prefs.getString("ui_diag","—"));
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
