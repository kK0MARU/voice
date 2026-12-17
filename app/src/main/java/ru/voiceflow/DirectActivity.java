package ru.voiceflow;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class DirectActivity extends Activity {
    private static final int BG=0xff10151c,CARD=0xff1d2834,INK=0xfff0f5f8,MUTED=0xffaebfcd,ACCENT=0xff8ce0cb;
    private static final int REQUEST=710;
    private SessionStore store;
    private TextView target,status,access,diagnostics;
    private Button start;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){refresh();h.postDelayed(this,700);}};
    static String destination(SessionStore s){
        String own=SessionRules.chatUrl(s.p.getString("direct_url",""));return own==null?s.destination():own;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);store=new SessionStore(this);build();
    }
    @Override protected void onResume(){super.onResume();h.removeCallbacks(tick);h.post(tick);}
    @Override protected void onPause(){h.removeCallbacks(tick);super.onPause();}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);return v;}
    private void add(LinearLayout p,View v,int gap){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);p.addView(v,lp);}
    private Button button(String s,boolean primary,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setMinHeight(dp(48));b.setTextColor(primary?BG:INK);b.setBackgroundTintList(ColorStateList.valueOf(primary?ACCENT:0xff334354));b.setOnClickListener(v->action.run());return b;}
    private LinearLayout card(LinearLayout root,String title){LinearLayout l=col();android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(CARD);d.setCornerRadius(dp(18));l.setBackground(d);l.setPadding(dp(16),dp(14),dp(16),dp(14));add(root,l,12);add(l,text(title,20,INK),0);return l;}
    private void build(){
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(BG);
        LinearLayout root=col();root.setPadding(dp(18),dp(18),dp(18),dp(22));sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());if(Build.VERSION.SDK_INT>=35)v.setPadding(dp(18)+in.left,dp(18)+in.top,dp(18)+in.right,dp(22)+in.bottom);return i;});
        add(root,text("VoiceFlow 2.2 · тест",14,ACCENT),0);
        add(root,text("Диктовка ChatGPT",29,INK),5);
        add(root,text("Эксперимент: ChatGPT распознаёт речь, VoiceFlow — только управляющие команды. Chrome должен быть открыт, экран разблокирован.",15,MUTED),7);
        LinearLayout setup=card(root,"1. Выбранный чат");
        target=text("",14,INK);add(setup,target,7);
        add(setup,button("Указать адрес чата",false,this::bind),6);
        add(setup,button("Открыть ChatGPT в Chrome",false,this::openChat),3);
        access=text("",14,MUTED);add(setup,access,8);
        add(setup,button("Специальные возможности Android",false,()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),4);
        LinearLayout run=card(root,"2. Тест голосового управления");
        status=text("",17,ACCENT);add(run,status,7);
        start=button("Включить тест",true,this::toggle);add(run,start,8);
        add(run,text("Запуск → Начало → диктуйте → Конец → повтор → Стоп. Плавающая панель покажет микрофон и кнопки ручной проверки.",15,INK),8);
        add(run,text("Сначала проверьте со встроенным микрофоном. Если уровень падает до нуля или Android сообщает о заглушении, нажмите «Конец» на панели вручную и проверьте расшифровку.",14,MUTED),5);
        LinearLayout diag=card(root,"Диагностика");
        diagnostics=text("",14,MUTED);diagnostics.setTextIsSelectable(true);add(diag,diagnostics,7);
        add(diag,button("Скопировать диагностику",false,()->{
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);cm.setPrimaryClip(ClipData.newPlainText("VoiceFlow test",diagnostics.getText()));toast("Диагностика скопирована");
        }),5);
        add(root,button("Обычный режим и история записей",false,()->startActivity(new Intent(this,SessionActivity.class))),10);
        refresh();
    }
    private void bind(){
        if(DirectVoiceService.current!=null){toast("Сначала выключите тест");return;}
        EditText e=new EditText(this);e.setSingleLine(false);e.setHint("https://chatgpt.com/c/…");String u=destination(store);if(u!=null)e.setText(u);
        LinearLayout form=col();form.setPadding(dp(16),dp(8),dp(16),dp(8));add(form,text("Скопируйте приватный URL из адресной строки Chrome. Не ссылку «Поделиться».",14,MUTED),0);add(form,e,6);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Адрес чата ChatGPT").setView(form).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();d.show();
        d.getButton(-1).setOnClickListener(v->{String url=SessionRules.chatUrl(e.getText().toString());if(url==null){e.setError("Нужен адрес существующего приватного чата");return;}store.p.edit().putString("direct_url",url).commit();d.dismiss();refresh();});
    }
    private void openChat(){try{String url=destination(store);startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url==null?"https://chatgpt.com/":url)).setPackage(ChatDispatch.CHROME));}catch(Exception e){toast("Установите Google Chrome");}}
    private void toggle(){
        if(DirectVoiceService.current!=null){stopService(new Intent(this,DirectVoiceService.class));return;}
        if(VoiceService.current!=null){toast("Выключите прослушивание в обычном режиме");return;}
        if(destination(store)==null){bind();return;}
        if(ControlService.current==null){toast("Сначала включите специальный доступ VoiceFlow");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}
        List<String> needed=new ArrayList<>();if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.RECORD_AUDIO);
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!needed.isEmpty()){requestPermissions(needed.toArray(new String[0]),REQUEST);return;}
        run();
    }
    private void run(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){toast("Разрешите микрофон");return;}
        if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){toast("Разрешите уведомления");return;}
        try{startForegroundService(new Intent(this,DirectVoiceService.class));}catch(Exception e){toast("Не удалось запустить: "+e.getMessage());}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] r){super.onRequestPermissionsResult(code,p,r);if(code==REQUEST)run();}
    private void refresh(){
        if(target==null)return;
        String u=destination(store);target.setText(u==null?"Не выбран":u);
        access.setText(ControlService.current==null?"Спецдоступ: выключен":"Спецдоступ: включён");
        boolean active=DirectVoiceService.current!=null;
        start.setText(active?"Выключить тест":"Включить тест");
        status.setText(active?DirectVoiceService.status:"Тест выключен");
        diagnostics.setText("Служба: "+DirectVoiceService.status+"\nМикрофон: "+DirectVoiceService.route+"\nУровень: "+DirectVoiceService.level+"%\nЗаглушение Android: "+(DirectVoiceService.silenced?"ДА":"нет")+"\nЗаглушение во время диктовки: "+(DirectVoiceService.everSilenced?"ДА":"не обнаружено")+"\nПиковый уровень при диктовке: "+DirectVoiceService.peakDuringDictation+"%\nУслышано: "+DirectVoiceService.heard+"\nЭтап: "+store.p.getString("direct_status","—")+"\nКнопки: "+store.p.getString("direct_labels","—"));
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
