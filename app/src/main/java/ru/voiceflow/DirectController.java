package ru.voiceflow;

import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;
import ru.voiceflow.DirectRules.Phase;

/** UI-only experiment, scoped to the user's configured private Chrome conversation. */
final class DirectController {
    private static final String CHROME=ChatDispatch.CHROME;
    private static final Set<String> START=set("dictate","dictate button","start dictation","начать диктовку","диктовать","диктовка","начать голосовой ввод","голосовой ввод");
    private static final Set<String> END=set("submit dictation","stop dictation","finish dictation","end dictation","transcribe","stop recording","finish recording","завершить диктовку","остановить диктовку","закончить диктовку","подтвердить диктовку","расшифровать","остановить запись","завершить запись");
    private static final Set<String> CANCEL=set("cancel dictation","cancel recording","отменить диктовку","отмена диктовки","отменить запись");
    private static final Set<String> SEND=set("send prompt","send message","send","отправить","отправить сообщение","отправить запрос");
    private static Set<String> set(String... a){return new HashSet<>(Arrays.asList(a));}
    private final ControlService svc;
    private final SessionStore store;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final WindowManager wm;
    private LinearLayout panel;
    private TextView title,level;
    private Button launch,begin,end,stop;
    private Phase phase=Phase.IDLE;
    private String target,owned="",endingSpoken="",candidate="",prompt="";
    private String status="Скажите «запуск»";
    private long deadline,stableSince,phaseSince;
    private boolean closed,sendAfter,fillFallback;
    private JSONObject job;
    private final List<String> tasks=new ArrayList<>();
    DirectController(ControlService svc){this.svc=svc;store=new SessionStore(svc);wm=svc.getSystemService(WindowManager.class);}
    private int dp(int px){return Math.round(px*svc.getResources().getDisplayMetrics().density);}
    void start(){
        panel=new LinearLayout(svc);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(9),dp(6),dp(9),dp(6));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff14212c);bg.setCornerRadius(dp(12));bg.setStroke(dp(1),0xff8ce0cb);panel.setBackground(bg);
        title=new TextView(svc);title.setTextColor(0xffe6f4f1);title.setTextSize(13);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);panel.addView(title);
        level=new TextView(svc);level.setTextColor(0xff93d4c6);level.setTextSize(11);panel.addView(level);
        launch=button("Запуск",()->command("launch",""));begin=button("Начало",()->command("begin",""));end=button("Конец",()->command("end",""));stop=button("Стоп",()->command("stop",""));
        row(launch,begin);row(end,stop);
        Button close=button("Выключить тест",()->svc.stopService(new Intent(svc,DirectVoiceService.class)));panel.addView(close,new LinearLayout.LayoutParams(-1,dp(31)));
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(dp(210),-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.END;lp.y=dp(110);lp.x=dp(7);
        wm.addView(panel,lp);
        publish("Скажите «запуск»");h.post(poll);
    }
    private Button button(String text,Runnable run){Button b=new Button(svc);b.setText(text);b.setTextSize(11);b.setAllCaps(false);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(2),0,dp(2),0);b.setOnClickListener(v->run.run());return b;}
    private void row(Button a,Button b){LinearLayout r=new LinearLayout(svc);r.addView(a,new LinearLayout.LayoutParams(0,dp(35),1));r.addView(b,new LinearLayout.LayoutParams(0,dp(35),1));panel.addView(r);}
    private boolean unlocked(){return svc.getSystemService(PowerManager.class).isInteractive()&&!svc.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private void publish(String text){
        status=text;store.p.edit().putString("direct_status",status).apply();updatePanel();
    }
    private void updatePanel(){
        if(panel==null)return;
        panel.setVisibility(unlocked()?View.VISIBLE:View.INVISIBLE);
        title.setText("VoiceFlow · "+status);
        String mic=DirectVoiceService.silenced?"Android ЗАГЛУШИЛ микрофон":DirectVoiceService.listening?"Микрофон "+DirectVoiceService.level+"%":"Модель загружается…";
        String heard=DirectVoiceService.heard;level.setText(mic+(heard.isEmpty()?"":"\n"+heard));
        launch.setEnabled(DirectRules.can(phase,"launch"));begin.setEnabled(DirectRules.can(phase,"begin"));
        end.setEnabled(DirectRules.can(phase,"end"));stop.setEnabled(DirectRules.can(phase,"stop"));
    }
    private void go(Phase p,long ms,String text){phase=p;DirectVoiceService.dictating=p==Phase.RECORDING;phaseSince=SystemClock.elapsedRealtime();deadline=phaseSince+ms;publish(text);if(p==Phase.READY||p==Phase.RECORDING)try{svc.getSystemService(Vibrator.class).vibrate(VibrationEffect.createOneShot(90,VibrationEffect.DEFAULT_AMPLITUDE));}catch(Exception ignored){}}
    private final Runnable poll=new Runnable(){@Override public void run(){
        if(closed)return;
        try{updatePanel();if(unlocked())step();}catch(Exception e){fail("Ошибка: "+e.getClass().getSimpleName());}
        if(!closed)h.postDelayed(this,450);
    }};
    void command(String key,String spoken){
        if(closed||!unlocked())return;
        if(!DirectRules.can(phase,key)){publish("Команда не подходит к текущему этапу: "+key);return;}
        try{
            if("launch".equals(key)){open();return;}
            AccessibilityNodeInfo root=browser();
            if(root==null){publish("Вернитесь в выбранный чат Chrome");return;}
            try{
                if(!verified(root)){publish("Адрес чата не подтверждён: "+shortUrl(root));return;}
                if("begin".equals(key)){begin(root);return;}
                if("end".equals(key)||"stop".equals(key)&&phase==Phase.RECORDING){
                    sendAfter="stop".equals(key);endingSpoken=spoken;end(root);return;
                }
                if("stop".equals(key))fill(root);
            }finally{root.recycle();}
        }catch(Exception e){fail("Ошибка: "+e.getMessage());}
    }
    private void open()throws Exception{
        target=DirectActivity.destination(store);if(target==null){publish("Сначала укажите приватный чат в настройках теста");return;}
        tasks.clear();owned="";prompt="";sendAfter=false;fillFallback=false;
        job=new JSONObject().put("id",UUID.randomUUID().toString()).put("created",System.currentTimeMillis())
            .put("title","Диктовка GPT "+SessionStore.date(System.currentTimeMillis())).put("alias","ChatGPT")
            .put("url",target).put("state","recording").put("body","").put("task_count",0).put("detail","Открываю чат");
        store.save(job);go(Phase.OPENING,45000,"Открываю выбранный чат");
        svc.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(target)).setPackage(CHROME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private AccessibilityNodeInfo browser(){
        AccessibilityNodeInfo root=svc.getRootInActiveWindow();
        if(root!=null){if(CHROME.equals(String.valueOf(root.getPackageName())))return root;root.recycle();}
        // Non-focusable accessibility overlay can be the active window on some ROMs.
        for(AccessibilityWindowInfo w:svc.getWindows()){
            if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!(w.isActive()||w.isFocused()))continue;
            AccessibilityNodeInfo r=w.getRoot();if(r==null)continue;if(CHROME.equals(String.valueOf(r.getPackageName())))return r;r.recycle();
        }
        return null;
    }
    private boolean verified(AccessibilityNodeInfo root){return target!=null&&target.equals(ChatDispatch.visibleUrl(root));}
    private String shortUrl(AccessibilityNodeInfo root){String url=ChatDispatch.visibleUrl(root);return url==null?"URL недоступен":"открыт другой чат";}
    private AccessibilityNodeInfo composer(AccessibilityNodeInfo root){return ChatDispatch.unique(root,true);}
    private String draft(AccessibilityNodeInfo c){return c==null?null:ChatDispatch.emptyComposer(c)?"":ChatDispatch.value(c);}
    private static String label(CharSequence t){return t==null?"":t.toString().trim().toLowerCase(Locale.ROOT);}
    private static AccessibilityNodeInfo action(AccessibilityNodeInfo root,Set<String> labels,boolean send){
        List<AccessibilityNodeInfo> nodes=new ArrayList<>();collect(root,labels,send,nodes,0);return nodes.size()==1?nodes.get(0):null;
    }
    private static void collect(AccessibilityNodeInfo n,Set<String> labels,boolean send,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>42||out.size()>1)return;
        if(n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()&&(labels.contains(label(n.getContentDescription()))||labels.contains(label(n.getText()))||send&&label(n.getViewIdResourceName()).endsWith("send-button"))){out.add(n);return;}
        for(int i=0;i<n.getChildCount();i++)collect(n.getChild(i),labels,send,out,d+1);
    }
    private static boolean present(AccessibilityNodeInfo root,Set<String> labels){return action(root,labels,false)!=null;}
    private void diagnose(AccessibilityNodeInfo root){
        List<String> a=new ArrayList<>();diag(root,a,0);
        store.p.edit().putString("direct_labels",a.isEmpty()?"Кнопки диктовки не раскрыты в интерфейсе Android":String.join(" · ",a)).apply();
    }
    private static void diag(AccessibilityNodeInfo n,List<String> a,int d){
        if(n==null||d>35||a.size()>=12)return;
        if(n.isVisibleToUser()&&n.isClickable()){
            String t=label(n.getContentDescription());if(t.isEmpty())t=label(n.getText());
            if(t.length()<=70&&t.matches(".*(dictat|recording|transcrib|voice mode|send prompt|диктов|голосов|расшифр|запись|отправить).*")&&!a.contains(t))a.add(t);
        }
        for(int k=0;k<n.getChildCount();k++)diag(n.getChild(k),a,d+1);
    }
    private boolean setText(AccessibilityNodeInfo c,String text){
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
        return c.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
    }
    private void begin(AccessibilityNodeInfo root)throws Exception{
        AccessibilityNodeInfo c=composer(root);String value=draft(c);
        if(c==null||value==null){publish("Не найдено поле сообщения");diagnose(root);return;}
        if(!DirectRules.exact(value,owned)){publish("В чате другой черновик; не изменяю его");return;}
        if(!value.isEmpty()){
            // Previous task has already been saved. Never clear a foreign draft.
            if(!setText(c,"")){publish("Chrome не разрешил очистить сохранённую задачу; проверьте черновик");return;}
            go(Phase.CLEARING,8000,"Жду очистки поля");return;
        }
        clickStart(root);
    }
    private void clickStart(AccessibilityNodeInfo root){
        AccessibilityNodeInfo mic=action(root,START,false);
        if(mic==null){diagnose(root);publish("Не найдена кнопка «Диктовать»");phase=Phase.READY;return;}
        if(!mic.performAction(AccessibilityNodeInfo.ACTION_CLICK)){publish("Не удалось нажать «Диктовать»");phase=Phase.READY;return;}
        owned="";candidate="";endingSpoken="";sendAfter=false;
        go(Phase.STARTING,18000,"Запускаю диктовку ChatGPT");
    }
    private void end(AccessibilityNodeInfo root){
        AccessibilityNodeInfo button=action(root,END,false);
        if(button==null){diagnose(root);sendAfter=false;publish("Не найдена безопасная кнопка завершения диктовки");return;}
        if(!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)){sendAfter=false;publish("Кнопка завершения не нажалась");return;}
        candidate="";stableSince=0;go(Phase.ENDING,45000,"ChatGPT расшифровывает задачу");
    }
    private void saveTask(String raw)throws Exception{
        owned=raw;String clean=DirectRules.clean(raw,endingSpoken);
        if(clean.isEmpty()){sendAfter=false;go(Phase.READY,0,"Пустая задача; скажите «начало»");return;}
        List<String> proposed=new ArrayList<>(tasks);proposed.add(clean);
        String body=DirectRules.numbered(proposed);
        if(body.length()>SessionRules.LIMIT)throw new IllegalStateException("Достигнут лимит текста");
        job.put("body",body).put("task_count",proposed.size()).put("detail","Задача "+proposed.size()+" сохранена");store.save(job);
        tasks.add(clean);go(Phase.READY,0,"Задач: "+tasks.size()+" · «начало» / «стоп»");
    }
    private void fill(AccessibilityNodeInfo root)throws Exception{
        if(tasks.isEmpty()){finish("saved","Нет задач для отправки");return;}
        AccessibilityNodeInfo c=composer(root);String text=draft(c);
        if(c==null||text==null||!DirectRules.exact(text,owned)){publish("Не подтверждён собственный черновик; задачи сохранены");return;}
        if(present(root,END)||present(root,CANCEL)){publish("Диктовка ещё идёт");return;}
        prompt=SessionStore.prompt(job);fillFallback=false;
        if(!setText(c,prompt)){if(!startInputFallback(c)){publish("Не удалось вставить общий текст; задачи сохранены");return;}}
        go(Phase.FILLING,14000,"Формирую общее сообщение");
    }
    private boolean startInputFallback(AccessibilityNodeInfo c){
        if(Build.VERSION.SDK_INT<33||fillFallback)return false;
        fillFallback=true;
        return c.isFocused()||c.performAction(AccessibilityNodeInfo.ACTION_FOCUS)||c.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
    private boolean commitFallback(AccessibilityNodeInfo c){
        if(Build.VERSION.SDK_INT<33||!c.isFocused())return false;
        android.accessibilityservice.InputMethod im=svc.getInputMethod();
        if(im==null||im.getCurrentInputEditorInfo()==null||!CHROME.equals(im.getCurrentInputEditorInfo().packageName)||im.getCurrentInputConnection()==null)return false;
        String old=draft(c);if(old==null||!DirectRules.exact(old,owned))return false;
        if(!old.isEmpty()){
            Bundle sel=new Bundle();sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,0);sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,old.length());
            if(!c.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION,sel)||!c.refresh()||c.getTextSelectionStart()!=0||c.getTextSelectionEnd()!=old.length())return false;
        }
        im.getCurrentInputConnection().commitText(prompt,1,null);return true;
    }
    private void step()throws Exception{
        if(phase==Phase.IDLE)return;
        long now=SystemClock.elapsedRealtime();
        if(phase!=Phase.READY&&phase!=Phase.RECORDING&&deadline>0&&now>deadline){fail("Таймаут: "+status);return;}
        AccessibilityNodeInfo root=browser();if(root==null)return;
        try{
            if(!verified(root)){
                if(phase==Phase.OPENING)publish("Жду точный адрес чата: "+shortUrl(root));
                // No action when route is unverified.
                return;
            }
            AccessibilityNodeInfo c=composer(root);String value=draft(c);
            if(phase==Phase.OPENING){
                if(c==null){publish("Адрес подтверждён; жду поле ввода");return;}
                if(!value.isEmpty()){fail("В выбранном чате есть черновик. Сначала сохраните/очистите его вручную");return;}
                diagnose(root);go(Phase.READY,0,"Чат готов · скажите «начало»");return;
            }
            if(phase==Phase.CLEARING){if(value!=null&&value.isEmpty()){owned="";clickStart(root);}return;}
            if(phase==Phase.STARTING){
                if(present(root,END)||present(root,CANCEL)){diagnose(root);go(Phase.RECORDING,0,"GPT записывает · скажите «конец»");}
                return;
            }
            if(phase==Phase.RECORDING){
                // If user ends dictation manually in Chrome, collect it without sending.
                if(!present(root,END)&&!present(root,CANCEL)&&present(root,START)&&value!=null&&!value.isEmpty()){
                    endingSpoken="";sendAfter=false;candidate="";stableSince=0;go(Phase.ENDING,35000,"Диктовка завершена; жду текст");
                }return;
            }
            if(phase==Phase.ENDING){
                if(present(root,END)||present(root,CANCEL)||c==null||value==null||value.trim().isEmpty())return;
                // Wait for the dictation control to return and the transcript to stabilize.
                if(!present(root,START))return;
                if(!value.equals(candidate)){candidate=value;stableSince=now;return;}
                if(now-stableSince<1600||now-phaseSince<2000)return;
                boolean send=sendAfter;sendAfter=false;saveTask(value);
                if(send&&!tasks.isEmpty())fill(root);return;
            }
            if(phase==Phase.FILLING){
                if(value!=null&&DirectRules.exact(value,prompt)){
                    if(present(root,END)||present(root,CANCEL))return;
                    AccessibilityNodeInfo send=action(root,SEND,true);
                    if(send==null){publish("Текст подтверждён; жду кнопку отправки");diagnose(root);return;}
                    job.put("state","sending").put("detail","Нажатие отправки; ожидается подтверждение");store.save(job);
                    go(Phase.SENDING,24000,"Отправляю один раз");
                    if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK))finish("uncertain","Нажатие не подтверждено; проверьте чат");
                    return;
                }
                if(value!=null&&DirectRules.exact(value,owned)&&now-phaseSince>1300){
                    if(!fillFallback){startInputFallback(c);}
                    else if(commitFallback(c)){phaseSince=now;owned=prompt;/* prevent repeating commit */}
                }return;
            }
            if(phase==Phase.SENDING){
                if((c==null||value.isEmpty())&&ChatDispatch.hasMarker(root,SessionStore.id(job),0))finish("sent","Готово: сообщение найдено в выбранном чате");
            }
        }finally{root.recycle();}
    }
    private void fail(String text){finish(phase==Phase.SENDING?"uncertain":"saved",text);}
    private void finish(String state,String detail){
        if(job!=null){
            try{job.put("state",state).put("body",DirectRules.numbered(tasks)).put("task_count",tasks.size()).put("detail",detail);store.save(job);}catch(Exception ignored){}
        }
        job=null;tasks.clear();target=null;owned="";phase=Phase.IDLE;DirectVoiceService.dictating=false;publish(detail);
    }
    void close(){
        if(closed)return;closed=true;h.removeCallbacks(poll);
        if(job!=null)finish(phase==Phase.SENDING?"uncertain":"saved","Тест остановлен; распознанные задачи сохранены");
        if(panel!=null){try{wm.removeViewImmediate(panel);}catch(Exception ignored){}panel=null;}
    }
}
