package ru.voiceflow;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private static final int BG=0xff10151c,CARD=0xff1d2834,INK=0xfff0f5f8,MUTED=0xffaebfcd,ACCENT=0xff8ce0cb;
    private static final int PICK_MODEL=101,PERMISSIONS=102,CAMERA_TEST=103;
    private Store store; private LinearLayout root, commandList; private TextView status,last,modelStatus,heard,accessStatus; private Button start,importButton;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static volatile boolean importing=false;
    private static volatile String importError="";
    private String pendingTest;
    private final Runnable ticker=new Runnable(){public void run(){refresh();ui.postDelayed(this,800);}};
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);store=new Store(this);createUi();
    }
    @Override protected void onResume(){super.onResume();refresh();ui.removeCallbacks(ticker);ui.post(ticker);}
    @Override protected void onPause(){ui.removeCallbacks(ticker);super.onPause();}
    private int dp(float v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return v;}
    private void add(LinearLayout p,View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);p.addView(v,lp);}
    private Button btn(String s,boolean primary,Runnable click){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?BG:INK);b.setBackgroundTintList(ColorStateList.valueOf(primary?ACCENT:0xff334354));b.setMinHeight(dp(48));b.setOnClickListener(v->click.run());return b;}
    private LinearLayout card(LinearLayout p,int gap){LinearLayout l=col();l.setBackground(bg(CARD,20));l.setPadding(dp(16),dp(15),dp(16),dp(15));add(p,l,gap);return l;}
    private void createUi(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        root=col();root.setPadding(dp(20),dp(20),dp(20),dp(28));scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());if(Build.VERSION.SDK_INT>=35) v.setPadding(dp(20)+in.left,dp(20)+in.top,dp(20)+in.right,dp(28)+in.bottom);return i;});
        add(root,text("VoiceFlow 2.2",12,ACCENT,true),0);add(root,text("Голосовые команды",29,INK,true),7);
        add(root,text("Твой голос — твои действия. Локальное распознавание русского языка.",15,MUTED,false),5);
        LinearLayout panel=card(root,20);add(panel,text("СЛУЖБА",12,ACCENT,true),0);
        status=text("Прослушивание выключено",20,INK,true);add(panel,status,8);
        start=btn("Начать прослушивание",true,this::toggle);add(panel,start,12);
        last=text(store.last(),14,MUTED,false);add(panel,last,8);
        heard=text("",13,MUTED,false);add(panel,heard,5);
        add(root,btn("Голосовые сессии · ChatGPT",true,()->startActivity(new Intent(this,SessionActivity.class))),10);
        LinearLayout control=card(root,12);
        add(control,text("Управление телефоном",18,INK,true),0);
        accessStatus=text("",14,MUTED,false);add(control,accessStatus,5);
        add(control,text("Для запуска приложений и управления сетями без нажатий включите службу VoiceFlow в специальных возможностях. Экран должен быть включён и разблокирован.",13,MUTED,false),5);
        add(control,btn("Включить специальный доступ",true,()->open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))),8);
        if(Build.VERSION.SDK_INT>=31) add(control,btn("Разрешить доступ к Bluetooth",false,()->requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},104)),3);
        LinearLayout model=card(root,12);add(model,text("Модель русского языка",18,INK,true),0);
        modelStatus=text("",14,MUTED,false);add(model,modelStatus,5);
        add(model,btn("Скачать модель (45 МБ)",false,()->open(new Intent(Intent.ACTION_VIEW,Uri.parse(ModelFiles.URL)))),8);
        importButton=btn("Импортировать ZIP модели",false,this::pickModel);add(model,importButton,2);
        add(root,text("МОИ КОМАНДЫ",13,ACCENT,true),24);
        add(root,btn("＋  Создать действие",true,()->edit(null)),8);
        commandList=col();add(root,commandList,0);drawCommands();
        LinearLayout options=card(root,22);add(options,text("Настройки",20,INK,true),0);
        Switch wake=new Switch(this);wake.setText("Слушать при выключенном экране");wake.setTextColor(INK);wake.setChecked(store.keepAwake());wake.setOnCheckedChangeListener((b,on)->{store.keepAwake(on);if(VoiceService.current!=null)toast("Применится после перезапуска прослушивания");});add(options,wake,8);
        add(options,text("Удерживает процессор активным; повышает расход батареи. Отключите для экономии, если фоновые команды не нужны при блокировке.",13,MUTED,false),4);
        TextView confidence=text("Порог уверенности: "+store.threshold()+"%",15,INK,true);add(options,confidence,14);
        SeekBar seek=new SeekBar(this);seek.setMax(50);seek.setProgress(store.threshold()-45);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int n,boolean user){confidence.setText("Порог уверенности: "+(n+45)+"%");if(user)store.threshold(n+45);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});add(options,seek,4);
        add(options,text("Выше — меньше случайных срабатываний. Фраза должна совпасть целиком. Используйте несколько вариантов произношения.",13,MUTED,false),4);
        add(options,btn("Настройки батареи Android",false,()->open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))),12);
        add(options,btn("Разрешения и сведения о приложении",false,()->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))),3);
        add(root,text("Микрофон активен только при включённом прослушивании. Аудио сохраняется только во время голосовой сессии. Текст отправляется только по вашему поручению. После перезагрузки потребуется включить службу через уведомление или экран приложения.",13,MUTED,false),20);
        refresh();
    }
    private void refresh(){if(status==null)return; boolean active=VoiceService.current!=null;
        if(accessStatus!=null)accessStatus.setText(ControlService.current!=null?"Служба подключена · управление без уведомлений":"Служба выключена · включите специальный доступ");status.setText(VoiceService.status);start.setText(active?"Остановить прослушивание":"Начать прослушивание");start.setEnabled(!importing);
        last.setText(store.last());heard.setText(active&&!VoiceService.heard.isEmpty()?"Распознано: «"+VoiceService.heard+"»":"");heard.setVisibility(active&&!VoiceService.heard.isEmpty()?View.VISIBLE:View.GONE);boolean ready=ModelFiles.ready(this);
        modelStatus.setText(importing?"Импорт и проверка модели…":ready?"Установлена · готова к работе":!importError.isEmpty()?importError:ModelFiles.bundled(this)?"Встроена · подготовится при первом запуске":"Не установлена. Скачайте ZIP и выберите его ниже.");importButton.setEnabled(!ready&&!importing&&!active);
    }
    private void drawCommands(){commandList.removeAllViews();List<Command> cs=store.commands();if(cs.isEmpty())add(commandList,text("Пока нет действий. Создайте первое.",15,MUTED,false),10);
        for(Command c:cs){LinearLayout box=card(commandList,9);LinearLayout header=row();TextView name=text(c.name,18,INK,true);header.addView(name,new LinearLayout.LayoutParams(0,-2,1));Switch enabled=new Switch(this);enabled.setContentDescription("Активность команды "+c.name);enabled.setChecked(c.enabled);header.addView(enabled);add(box,header,0);
            add(box,text(Actions.label(this,c.action),13,ACCENT,false),5);add(box,text("«"+String.join("»  /  «",c.phrases)+"»",15,MUTED,false),6);
            enabled.setOnCheckedChangeListener((v,on)->{List<Command> now=store.commands();for(int k=0;k<now.size();k++){Command x=now.get(k);if(x.id.equals(c.id))now.set(k,new Command(x.id,x.name,x.action,x.phrases,on));}save(now);});
            LinearLayout buttons=row();for(Button b:new Button[]{btn("Тест",false,()->test(c.action)),btn("Изменить",false,()->edit(c)),btn("Удалить",false,()->delete(c))}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(2),0,dp(2),0);buttons.addView(b,lp);}add(box,buttons,9);
        }
    }
    private void save(List<Command> list){try{store.save(list);}catch(Exception e){toast(e.getMessage());}drawCommands();}
    private void delete(Command c){new AlertDialog.Builder(this).setTitle("Удалить действие?").setMessage(c.name).setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,w)->{List<Command> cs=store.commands();cs.removeIf(x->x.id.equals(c.id));save(cs);}).show();}
    private void edit(Command original){
        LinearLayout form=col();form.setPadding(dp(20),dp(8),dp(20),dp(8));
        EditText name=new EditText(this);name.setSingleLine(true);name.setHint("Название действия");name.setText(original==null?"":original.name);add(form,name,0);
        add(form,text("Действие",14,MUTED,true),10);Spinner choices=new Spinner(this);
        List<String> ids=new ArrayList<>(Arrays.asList(Actions.IDS));List<String> labels=new ArrayList<>(Arrays.asList(Actions.LABELS));
        PackageManager pm=getPackageManager();List<ResolveInfo> apps=pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);apps.sort((a,b)->a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));
        for(ResolveInfo info:apps){String id="app:"+info.activityInfo.packageName;if(!ids.contains(id)&&!id.equals("app:"+getPackageName())){ids.add(id);labels.add("Открыть "+info.loadLabel(pm));}}
        if(original!=null&&!ids.contains(original.action)){ids.add(original.action);labels.add(Actions.label(this,original.action));}
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);choices.setAdapter(adapter);if(original!=null)choices.setSelection(ids.indexOf(original.action));add(form,choices,4);
        EditText phrases=new EditText(this);phrases.setHint("ниче не видно\nничего не видно");phrases.setMinLines(3);phrases.setGravity(Gravity.TOP);phrases.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);if(original!=null)phrases.setText(String.join("\n",original.phrases));add(form,text("Фразы (каждая с новой строки)",14,MUTED,true),12);add(form,phrases,0);
        add(form,text("Запуск приложений и управление сетями без уведомлений требуют службы VoiceFlow в специальных возможностях.",13,MUTED,false),8);
        ScrollView sc=new ScrollView(this);sc.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(original==null?"Новое действие":"Редактировать действие").setView(sc).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String title=name.getText().toString().trim();List<String> ps=Command.parsePhrases(phrases.getText().toString());String action=ids.get(choices.getSelectedItemPosition());if(title.isEmpty())title=Actions.label(this,action);if(ps.isEmpty()){phrases.setError("Добавьте хотя бы одну фразу");return;}if(ps.size()>25||ps.stream().anyMatch(x->x.length()>150)){phrases.setError("До 25 фраз, до 150 символов каждая");return;}
            String id=original==null?UUID.randomUUID().toString():original.id;List<Command> cs=store.commands();String dup=Command.duplicate(cs,id,ps);if(dup!=null){phrases.setError("Уже используется: "+dup);return;}
            Command c=new Command(id,title,action,ps,original==null||original.enabled);int index=-1;for(int k=0;k<cs.size();k++)if(cs.get(k).id.equals(id)){index=k;break;}if(index<0)cs.add(c);else cs.set(index,c);try{store.save(cs);dialog.dismiss();drawCommands();}catch(Exception e){toast(e.getMessage());}
        });
    }
    private void test(String action){if((ControlService.isNetworkAction(action))&&ControlService.current==null){toast("Сначала включите специальный доступ VoiceFlow");open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}if(action.startsWith("bt_")&&Build.VERSION.SDK_INT>=31&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},104);toast("После разрешения повторите тест");return;}if(action.startsWith("torch_")&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){pendingTest=action;requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_TEST);return;}try{String s=Actions.run(this,action,true);store.last("Ручной тест · "+s);toast(s);}catch(Exception e){toast("Ошибка: "+e.getMessage());}refresh();}
    protected void toggle(){if(DirectVoiceService.current!=null){toast("Сначала выключите тест прямой диктовки");return;}if(VoiceService.current!=null){store.wanted(false);stopService(new Intent(this,VoiceService.class));return;}if(!ModelFiles.ready(this)&&!ModelFiles.bundled(this)){toast("Сначала импортируйте модель");return;}List<String> needed=new ArrayList<>();if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.RECORD_AUDIO);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if(Build.VERSION.SDK_INT>=31&&(store.commands().stream().anyMatch(c->c.enabled&&c.action.startsWith("bt_"))||!new SessionStore(this).microphone().isEmpty())&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.BLUETOOTH_CONNECT);
        boolean torch=store.commands().stream().anyMatch(c->c.enabled&&c.action.startsWith("torch_"));if(torch&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)needed.add(Manifest.permission.CAMERA);
        if(!needed.isEmpty()){requestPermissions(needed.toArray(new String[0]),PERMISSIONS);return;}startListening();}
    private void startListening(){if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){toast("Разрешение микрофона обязательно");return;}if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){toast("Разрешите уведомления в настройках приложения");return;}try{startForegroundService(new Intent(this,VoiceService.class));getSystemService(NotificationManager.class).cancel(Notifications.BOOT_ID);}catch(Exception e){toast("Запуск не удался: "+e.getMessage());}}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){super.onRequestPermissionsResult(code,p,grants);if(code==PERMISSIONS)startListening();if(code==CAMERA_TEST&&pendingTest!=null){String action=pendingTest;pendingTest=null;if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)test(action);else toast("Камера не разрешена");}}
    private void pickModel(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);try{startActivityForResult(i,PICK_MODEL);}catch(Exception e){toast("Нет файлового менеджера");}}
    @Override protected void onActivityResult(int code,int result,Intent data){super.onActivityResult(code,result,data);if(code!=PICK_MODEL||result!=RESULT_OK||data==null||data.getData()==null||importing)return;Uri uri=data.getData();importing=true;importError="";refresh();Context app=getApplicationContext();new Thread(()->{try{ModelFiles.install(app,uri);}catch(Exception|LinkageError e){importError="Ошибка импорта: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}finally{importing=false;}},"voiceflow-import").start();}
    private void open(Intent i){try{startActivity(i);}catch(Exception e){toast("Не удалось открыть: "+e.getMessage());}}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}

