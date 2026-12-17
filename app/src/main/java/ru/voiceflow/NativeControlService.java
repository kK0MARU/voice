package ru.voiceflow;

import android.accessibilityservice.AccessibilityService;
import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.view.accessibility.*;
import org.json.JSONObject;
import java.util.*;

/** One explicitly authorized delivery. No Chrome, gestures, credentials or private APIs. */
public final class NativeControlService extends AccessibilityService {
    static final String CHAT="com.openai.chatgpt";
    static volatile NativeControlService current;
    private static final String[] MENU={"open sidebar","open navigation menu","open navigation drawer","open menu","show sidebar","toggle sidebar","open drawer","menu","открыть боковую панель","открыть боковое меню","открыть меню","меню","показать боковую панель","открыть панель навигации"};
    private static final String[] SEARCH={"search chats","search conversations","search","поиск чатов","поиск разговоров","поиск","найти чат"};
    private static final String[] NEW_CHAT={"new chat","новый чат","start new chat","создать чат"};
    private static final String[] ADD={"add attachments","attach files","add files","attach","attachment","add photos and files","add photos or files","add files or photos","plus","add","прикрепить","прикрепить файлы","добавить","добавить файлы","добавить вложение","добавить вложения","добавить фото и файлы"};
    private static final String[] FILES={"files","upload files","add files","browse files","upload from device","choose file","documents","file","файлы","загрузить файлы","загрузить файл","документы","файл","выбрать файл","открыть файл","с устройства"};
    private static final String[] SEND={"send","send message","send prompt","отправить","отправить сообщение","отправить запрос"};
    private static final String[] ROOTS={"show roots","show navigation drawer","open navigation drawer","show locations","показать корневые папки","открыть панель навигации","показать места","показать меню","открыть меню"};
    private static final String[] DOWNLOADS={"downloads","загрузки","скачанные файлы","download"};
    private static final String[] DOC_SEARCH={"search","search files","поиск","поиск файлов","найти"};
    private static final String[] HINT={"message chatgpt","ask anything","ask chatgpt","message","сообщение","сообщение chatgpt","напишите сообщение","спросите что угодно","спросить что угодно","введите сообщение"};
    private final Handler h=new Handler(Looper.getMainLooper());
    private NativeCaptureStore store;
    private JSONObject job;
    private String id,target,filename,prompt,progress="";
    private int phase; // 1 open drawer, 2 history, 3 search field, 4 search results, 5 composer, 6 plus, 7 file menu, 8 picker, 9 attached, 10 clicked
    private long started,changed;
    private boolean closed,rootOpened,downloadsOpened,folderOpened,docSearchOpened,docQuerySet;
    boolean busy(){return job!=null;}
    @Override protected void onServiceConnected(){
        super.onServiceConnected();current=this;closed=false;store=new NativeCaptureStore(this);
        if(NativeAudioService.current==null)store.recover();kick();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){ }
    @Override public void onInterrupt(){stopAttempt("Специальные возможности прерваны");}
    @Override public boolean onUnbind(Intent i){disconnect();return super.onUnbind(i);}
    @Override public void onDestroy(){disconnect();super.onDestroy();}
    private void disconnect(){closed=true;stopAttempt("Спецдоступ отключён");h.removeCallbacksAndMessages(null);if(current==this)current=null;}
    private void stopAttempt(String message){if(job!=null)finish(phase==10?"uncertain":"error",message);else h.removeCallbacks(poll);}
    void kick(){if(!closed){h.removeCallbacks(poll);h.post(poll);}}
    private void schedule(long ms){if(!closed){h.removeCallbacks(poll);h.postDelayed(poll,ms);}}
    private final Runnable poll=()->{try{step();}catch(Exception e){if(job!=null)finish(phase==10?"uncertain":"error","Ошибка интерфейса: "+e.getMessage());else schedule(5000);}};
    private boolean unlocked(){return getSystemService(PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private boolean connected(){ConnectivityManager c=getSystemService(ConnectivityManager.class);Network n=c.getActiveNetwork();NetworkCapabilities cap=n==null?null:c.getNetworkCapabilities(n);return cap!=null&&cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);}
    private static boolean picker(String p){return "com.google.android.documentsui".equals(p)||"com.android.documentsui".equals(p);}
    private void step()throws Exception{
        if(closed||store==null)return;
        long now=SystemClock.elapsedRealtime();
        if(job==null){
            JSONObject q=store.queued();if(q==null)return;
            if(NativeAudioService.current!=null){schedule(800);return;}
            if(!unlocked()||!connected()){store.status(!unlocked()?"Аудио сохранено · жду разблокировки":"Аудио сохранено · жду интернет");schedule(4000);return;}
            job=q;id=q.getString("id");target=q.getString("title");filename=q.getString("filename");
            prompt=NativeCapturePlan.prompt(id,q.optString("marks"));
            if(target.trim().isEmpty()||q.optString("export_uri").isEmpty()){finish("error","Нет названия чата или доступного WAV");return;}
            started=changed=now;phase=1;rootOpened=downloadsOpened=folderOpened=docSearchOpened=docQuerySet=false;progress="";
            report("Открываю приложение ChatGPT");
            Intent i=getPackageManager().getLaunchIntentForPackage(CHAT);
            if(i==null){finish("error","Приложение ChatGPT не найдено");return;}
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);schedule(1000);return;
        }
        if(!unlocked()||!connected()){finish(phase==10?"uncertain":"error","Отправка остановлена: экран заблокирован или нет интернета");return;}
        JSONObject live=store.get(id);
        if(live==null||phase<10&&!"queued".equals(live.optString("state"))){job=null;return;}
        if(now-started>110000||now-changed>(phase==9?42000:phase==10?25000:23000)){
            finish(phase==10?"uncertain":"error","Не удалось подтвердить этап: "+progress+". Запись сохранена; повторной отправки не будет.");return;
        }
        AccessibilityNodeInfo r=getRootInActiveWindow();if(r==null){schedule(600);return;}
        try{
            String pkg=String.valueOf(r.getPackageName());
            if(!CHAT.equals(pkg)&&!picker(pkg)){schedule(750);return;}
            if(now-changed>4500)store.prefs.edit().putString("ui_diag","Этап "+phase+" · "+pkg+"\n"+diagnostics(r)).apply();
            if(picker(pkg)){
                if(phase==7){phase=8;changed=now;report("Выбираю WAV в системном проводнике");}
                if(phase!=8){schedule(600);return;}
                AccessibilityNodeInfo file=uniqueClick(r,new String[]{filename});
                if(file!=null){click(file);advance(9,"Проверяю прикреплённое аудио",now);return;}
                if(docSearchOpened&&!docQuerySet){
                    AccessibilityNodeInfo input=edit(r,false);
                    if(input!=null&&set(input,filename)){docQuerySet=true;changed=now;schedule(1100);return;}
                }
                if(!docSearchOpened){
                    AccessibilityNodeInfo search=uniqueClick(r,DOC_SEARCH);
                    if(search!=null){click(search);docSearchOpened=true;changed=now;schedule(650);return;}
                }
                if(!folderOpened){
                    AccessibilityNodeInfo folder=uniqueClick(r,new String[]{"VoiceFlow"});
                    if(folder!=null){click(folder);folderOpened=true;changed=now;schedule(650);return;}
                }
                if(!downloadsOpened){
                    AccessibilityNodeInfo down=uniqueClick(r,DOWNLOADS);
                    if(down!=null){click(down);downloadsOpened=true;changed=now;schedule(650);return;}
                }
                if(!rootOpened){
                    AccessibilityNodeInfo roots=uniqueClick(r,ROOTS);
                    if(roots!=null){click(roots);rootOpened=true;changed=now;schedule(650);return;}
                }
                schedule(600);return;
            }
            // All operations below are restricted to the installed ChatGPT package.
            if(phase==1){
                if(drawer(r)){advance(2,"Ищу точное название в истории",now);return;}
                AccessibilityNodeInfo menu=uniqueClick(r,MENU);
                if(menu!=null){click(menu);advance(2,"Открываю историю чатов",now);return;}
            }else if(phase==2||phase==4){
                // Only use a title when the history or search view is open, never a message in a chat.
                boolean history=drawer(r)||phase==4&&edit(r,false)!=null;
                if(history){
                    List<AccessibilityNodeInfo> matches=matching(r,new String[]{target});
                    matches.removeIf(n->edit(n,false)!=null);
                    if(matches.size()>1){finish("error","Название найдено несколько раз. Переименуйте целевой чат.");return;}
                    if(matches.size()==1){click(matches.get(0));advance(5,"Чат выбран по точному названию; проверяю пустой ввод",now);return;}
                    if(phase==2){AccessibilityNodeInfo search=uniqueClick(r,SEARCH);if(search!=null){click(search);advance(3,"Ищу чат по названию",now);return;}}
                }
            }else if(phase==3){
                AccessibilityNodeInfo field=edit(r,false);
                if(field!=null&&set(field,target)){advance(4,"Ожидаю точное совпадение названия",now);return;}
            }else if(phase==5){
                AccessibilityNodeInfo c=composer(r);
                if(c!=null&&!drawer(r)&&now-changed>1000){
                    if(!empty(c)){finish("error","В выбранном чате есть черновик. Не заменяю его.");return;}
                    if(!set(c,prompt)){finish("error","ChatGPT не разрешил заполнить текст");return;}
                    advance(6,"Проверяю текст и кнопку вложения",now);return;
                }
            }else if(phase==6){
                AccessibilityNodeInfo c=composer(r);
                if(c!=null&&same(value(c),prompt)&&!drawer(r)){
                    AccessibilityNodeInfo add=uniqueClick(r,ADD);
                    if(add!=null){click(add);advance(7,"Открываю меню вложений",now);return;}
                }
            }else if(phase==7){
                AccessibilityNodeInfo files=uniqueClick(r,FILES);
                if(files!=null){click(files);advance(8,"Открываю системный выбор файлов",now);return;}
            }else if(phase==9){
                AccessibilityNodeInfo c=composer(r);
                if(c!=null&&same(value(c),prompt)&&!drawer(r)&&ChatDispatch.hasMarker(r,filename,0)){
                    AccessibilityNodeInfo send=uniqueClick(r,SEND);
                    if(send!=null&&now-changed>1500){
                        store.state(id,"sending","Подтверждены вложение и текст · выполняю одно нажатие");
                        phase=10;changed=now;progress="Подтверждаю отправку";
                        if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish("uncertain","Не получено подтверждение нажатия; проверьте чат.");return;}
                        schedule(800);return;
                    }
                }
            }else if(phase==10){
                AccessibilityNodeInfo c=composer(r);
                if((c==null||empty(c))&&!drawer(r)&&ChatDispatch.hasMarker(r,id,0)){
                    finish("sent","Сообщение обнаружено в выбранном чате; выполнение поручено ChatGPT");return;
                }
            }
        }finally{r.recycle();}
        schedule(650);
    }
    private void advance(int next,String s,long now)throws Exception{phase=next;changed=now;report(s);schedule(650);}
    private void report(String s)throws Exception{progress=s;store.state(id,"queued",s);}
    private void finish(String state,String detail){
        String done=id;job=null;id=target=filename=prompt=null;phase=0;
        if(done!=null)try{
            store.state(done,state,detail);Notifications.event(this,39,"VoiceFlow · "+("sent".equals(state)?"отправлено":"проверьте запись"),detail,
                PendingIntent.getActivity(this,390,new Intent(this,NativeAudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        }catch(Exception ignored){}
        h.removeCallbacks(poll);
    }
    private static String value(AccessibilityNodeInfo n){return n.getText()==null?"":n.getText().toString();}
    private static String label(CharSequence t){return t==null?"":t.toString().trim().toLowerCase(Locale.ROOT);}
    private static boolean same(String a,String b){return SessionRules.canonicalText(a).equals(SessionRules.canonicalText(b));}
    private static boolean matches(AccessibilityNodeInfo n,String[] labels){
        if(!n.isVisibleToUser())return false;
        String t=label(n.getText()),d=label(n.getContentDescription()),hint=label(n.getHintText());
        for(String l:labels){String s=label(l);if(s.equals(t)||s.equals(d)||s.equals(hint))return true;}return false;
    }
    private static AccessibilityNodeInfo ancestor(AccessibilityNodeInfo n){
        for(int i=0;n!=null&&i<5;i++,n=n.getParent())if(n.isClickable()&&n.isEnabled()&&n.isVisibleToUser())return n;return null;
    }
    private static void collect(AccessibilityNodeInfo n,String[] labels,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>44||out.size()>2)return;
        if(matches(n,labels)){AccessibilityNodeInfo c=ancestor(n);if(c!=null&&!out.contains(c))out.add(c);}
        for(int k=0;k<n.getChildCount();k++)collect(n.getChild(k),labels,out,d+1);
    }
    private static List<AccessibilityNodeInfo> matching(AccessibilityNodeInfo r,String[] labels){
        List<AccessibilityNodeInfo> list=new ArrayList<>();collect(r,labels,list,0);return list;
    }
    private static AccessibilityNodeInfo uniqueClick(AccessibilityNodeInfo n,String[] labels){List<AccessibilityNodeInfo> list=matching(n,labels);return list.size()==1?list.get(0):null;}
    private static boolean drawer(AccessibilityNodeInfo r){return uniqueClick(r,SEARCH)!=null&&uniqueClick(r,NEW_CHAT)!=null;}
    private static void collectEdits(AccessibilityNodeInfo n,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>44||out.size()>2)return;
        if(n.isEditable()&&n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword()){out.add(n);return;}
        for(int k=0;k<n.getChildCount();k++)collectEdits(n.getChild(k),out,d+1);
    }
    private static AccessibilityNodeInfo edit(AccessibilityNodeInfo r,boolean composer){
        List<AccessibilityNodeInfo> list=new ArrayList<>();collectEdits(r,list,0);
        if(list.size()!=1)return null;AccessibilityNodeInfo n=list.get(0);
        if(!composer)return n;
        if(matches(n,HINT)||!value(n).isEmpty()||uniqueClick(r,ADD)!=null||uniqueClick(r,SEND)!=null)return n;
        return null;
    }
    private static AccessibilityNodeInfo composer(AccessibilityNodeInfo r){
        AccessibilityNodeInfo c=ChatDispatch.unique(r,true);return c!=null?c:edit(r,true);
    }
    private static boolean empty(AccessibilityNodeInfo n){return value(n).trim().isEmpty()||n.isShowingHintText()&&matches(n,HINT);}
    private static boolean set(AccessibilityNodeInfo n,String s){
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,s);return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
    }
    private static void click(AccessibilityNodeInfo n)throws Exception{if(!n.performAction(AccessibilityNodeInfo.ACTION_CLICK))throw new IllegalStateException("Нативная кнопка не приняла нажатие");}
    private static String diagnostics(AccessibilityNodeInfo r){LinkedHashSet<String> a=new LinkedHashSet<>();diag(r,a,0);return String.join(" | ",a);}
    private static void diag(AccessibilityNodeInfo n,Set<String> a,int d){
        if(n==null||d>32||a.size()>=26)return;
        if(n.isVisibleToUser()&&(n.isClickable()||n.isEditable())){
            String s=n.isEditable()?String.valueOf(n.getHintText()):String.valueOf(n.getContentDescription());
            if(!s.equals("null")&&!s.isEmpty()&&s.length()<80)a.add(s);
        }
        for(int k=0;k<n.getChildCount();k++)diag(n.getChild(k),a,d+1);
    }
}
