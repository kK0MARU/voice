package ru.voiceflow;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Path;
import android.graphics.Rect;
import android.net.*;
import android.os.*;
import android.view.accessibility.*;
import android.widget.Toast;
import org.json.JSONObject;
import java.util.*;

/** Verified native navigation with physical touch input. No browser, tokens, or private network API. */
public final class NativeControlService extends AccessibilityService {
    static final String CHAT="com.openai.chatgpt";
    static volatile NativeControlService current;
    private static final String[] MENU={"open sidebar","open navigation menu","open navigation drawer","open menu","show sidebar","toggle sidebar","open drawer","menu","sidebar","открыть боковую панель","открыть боковое меню","открыть меню","меню","показать боковую панель","открыть панель навигации"};
    private static final String[] SEARCH={"search chats","search conversations","search","поиск чатов","поиск разговоров","поиск","найти чат","искать","search your chats"};
    private static final String[] NEW_CHAT={"new chat","новый чат","start new chat","создать чат","compose"};
    private static final String[] HISTORY={"chat history","history","your chats","chats","история чатов","история","чаты","ваши чаты","недавние","recent chats"};
    private static final String[] LIBRARY={"library","projects","библиотека","проекты","gpts"};
    private static final String[] ADD={"add attachments","attach files","add files","attach","attachment","add photos and files","add photos or files","add files or photos","plus","add","upload","add attachment","attach file","composer add","прикрепить","прикрепить файлы","добавить","добавить файлы","добавить вложение","добавить вложения","добавить фото и файлы","добавить файл"};
    private static final String[] FILES={"files","upload files","add files","browse files","upload from device","choose file","documents","file","browse","upload file","файлы","загрузить файлы","загрузить файл","документы","файл","выбрать файл","открыть файл","с устройства","обзор"};
    private static final String[] SEND={"send","send message","send prompt","send request","composer send","отправить","отправить сообщение","отправить запрос"};
    private static final String[] REMOVE={"remove attachment","remove file","remove","delete attachment","remove attached file","удалить вложение","удалить файл","удалить прикреплённый файл","убрать вложение"};
    private static final String[] ROOTS={"show roots","show navigation drawer","open navigation drawer","show locations","open menu","показать корневые папки","открыть панель навигации","показать места","показать меню","открыть меню"};
    private static final String[] DOWNLOADS={"downloads","загрузки","скачанные файлы","download"};
    private static final String[] DOC_SEARCH={"search","search files","поиск","поиск файлов","найти"};
    private static final String[] OPEN={"open","select","choose","открыть","выбрать","готово","done"};
    private static final String[] HINT={"message chatgpt","ask anything","ask chatgpt","message","сообщение","сообщение chatgpt","напишите сообщение","спросите что угодно","спросить что угодно","введите сообщение"};
    private static final int DRAWER=1,HISTORY_LIST=2,SEARCH_INPUT=3,SEARCH_RESULT=4,CHAT_OPEN=5,PLUS=6,FILE_MENU=7,PICKER=8,FILE_SELECTED=9,WRITE=10,VERIFY=11,SENT_CLICK=12;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Set<String> pickerPackages=new HashSet<>(Arrays.asList("com.google.android.documentsui","com.android.documentsui"));
    private NativeCaptureStore store;
    private JSONObject job;
    private String id,target,filename,prompt,progress="",trace="";
    private int phase,swipeIndex,swipeUsed,scrolls,inputAttempts;
    private int[] swipeOrder;
    private long started,changed,lastInput,actionAt;
    private boolean closed,test,menuTried,rootsTried,providerTried,downloadsTried,folderTried,docSearchTried,docQuerySet,confirmFileTried,fileSelected,chatSelected,sendIssued,plusFallbackTried;
    boolean busy(){return job!=null||test;}
    @Override protected void onServiceConnected(){
        super.onServiceConnected();current=this;closed=false;store=new NativeCaptureStore(this);
        if(Build.VERSION.SDK_INT>=33){AccessibilityServiceInfo info=getServiceInfo();if(info!=null){info.flags|=AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;setServiceInfo(info);}}
        discoverPickers();
        if(NativeAudioService.current==null)store.recover();kick();
    }
    private void discoverPickers(){
        for(String action:new String[]{Intent.ACTION_OPEN_DOCUMENT,Intent.ACTION_GET_CONTENT}){
            Intent i=new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            for(ResolveInfo ri:getPackageManager().queryIntentActivities(i,PackageManager.MATCH_DEFAULT_ONLY)){
                if(ri.activityInfo!=null&&(ri.activityInfo.applicationInfo.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0)
                    pickerPackages.add(ri.activityInfo.packageName);
            }
        }
        pickerPackages.remove(CHAT);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e){ }
    @Override public void onInterrupt(){stopAttempt("Специальные возможности прерваны");}
    @Override public boolean onUnbind(Intent i){disconnect();return super.onUnbind(i);}
    @Override public void onDestroy(){disconnect();super.onDestroy();}
    private void disconnect(){closed=true;stopAttempt("Спецдоступ отключён");h.removeCallbacksAndMessages(null);if(current==this)current=null;}
    private void stopAttempt(String message){if(busy())finish(sendIssued?"uncertain":"error",message);else h.removeCallbacks(poll);}
    void cancelByUser(){stopAttempt("Автоматизация остановлена пользователем");}
    void testOpen(String title){
        if(busy()||store.queued()!=null||NativeAudioService.current!=null)throw new IllegalStateException("Сначала завершите текущую отправку");
        if(title==null||title.trim().isEmpty())throw new IllegalArgumentException("Укажите название чата");
        test=true;target=title.trim();id=null;
        try{begin();}catch(Exception e){finish("error","Тест: "+e.getMessage());}
    }
    void kick(){if(!closed){h.removeCallbacks(poll);h.post(poll);}}
    private void schedule(long ms){if(!closed){h.removeCallbacks(poll);h.postDelayed(poll,ms);}}
    private final Runnable poll=()->{try{step();}catch(Exception e){if(busy())finish(sendIssued?"uncertain":"error","Ошибка интерфейса: "+e.getMessage());else if(!closed)schedule(5000);}};
    private boolean unlocked(){return getSystemService(PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private boolean connected(){ConnectivityManager c=getSystemService(ConnectivityManager.class);Network n=c.getActiveNetwork();NetworkCapabilities cap=n==null?null:c.getNetworkCapabilities(n);return cap!=null&&cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);}
    private boolean picker(String p){return pickerPackages.contains(p);}
    private void begin()throws Exception{
        started=changed=SystemClock.elapsedRealtime();actionAt=0;lastInput=0;phase=DRAWER;swipeIndex=swipeUsed=scrolls=inputAttempts=0;
        swipeOrder=NativeUiRules.swipeOrder(store.prefs.getInt("menu_direction",0));
        menuTried=rootsTried=providerTried=downloadsTried=folderTried=docSearchTried=docQuerySet=confirmFileTried=fileSelected=chatSelected=sendIssued=plusFallbackTried=false;trace="";progress="";
        report("Открываю приложение ChatGPT");
        Intent i=getPackageManager().getLaunchIntentForPackage(CHAT);
        if(i==null)throw new IllegalStateException("Приложение ChatGPT не найдено");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);schedule(1000);
    }
    private void step()throws Exception{
        if(closed||store==null)return;
        long now=SystemClock.elapsedRealtime();
        if(!busy()){
            JSONObject q=store.queued();if(q==null)return;
            if(NativeAudioService.current!=null){schedule(800);return;}
            if(!unlocked()||!connected()){store.status(!unlocked()?"Аудио сохранено · жду разблокировки":"Аудио сохранено · жду интернет");schedule(4000);return;}
            job=q;id=q.getString("id");target=q.getString("title");filename=q.getString("filename");
            prompt=NativeCapturePlan.prompt(id,q.optString("marks"));
            if(target.trim().isEmpty()||q.optString("export_uri").isEmpty()){finish("error","Нет названия чата или доступного WAV");return;}
            begin();return;
        }
        if(!unlocked()||!connected()){finish(sendIssued?"uncertain":"error","Действие остановлено: экран заблокирован или нет интернета");return;}
        if(!test){
            JSONObject live=store.get(id);
            if(live==null||!sendIssued&&!"queued".equals(live.optString("state"))){reset();return;}
        }
        long timeout=phase==PICKER||phase==FILE_SELECTED?65000:phase==SENT_CLICK?30000:phase==VERIFY?35000:30000;
        if(now-started>180000||now-changed>timeout){finish(sendIssued?"uncertain":"error","Не удалось подтвердить этап: "+progress+". "+(test?"Ничего не отправлялось.":"Запись сохранена; повторной отправки не будет."));return;}
        if(now-actionAt<650){schedule(400);return;}
        AccessibilityNodeInfo r=getRootInActiveWindow();if(r==null){schedule(500);return;}
        try{
            String pkg=String.valueOf(r.getPackageName());
            if(!CHAT.equals(pkg)&&!picker(pkg)){
                store.prefs.edit().putString("ui_diag","Этап "+phase+" · ждём ChatGPT/проводник, сейчас "+pkg+"\n"+trace).apply();
                schedule(750);return;
            }
            NativeUi ui=new NativeUi(r);
            store.prefs.edit().putString("ui_diag","Этап "+phase+" · "+pkg+"\n"+trace+"\n"+ui.diagnostics()).apply();
            if(picker(pkg)){filePicker(ui,now);return;}
            // All remaining touches are confined to the installed ChatGPT package.
            boolean drawer=drawer(ui);
            if((phase==DRAWER||phase==HISTORY_LIST)&&(swipeIndex>0||menuTried)&&ui.has(SEARCH)&&!ui.title(target).isEmpty())drawer=true;
            switch(phase){
                case DRAWER:
                    if(drawer){
                        if(swipeUsed!=0)store.prefs.edit().putInt("menu_direction",swipeUsed).apply();
                        advance(HISTORY_LIST,"История открыта · ищу точное название");return;
                    }
                    if(now-changed>650&&swipeIndex<swipeOrder.length){
                        swipeUsed=swipeOrder[swipeIndex++];horizontal(ui.screen,swipeUsed);
                        action("Свайп "+(swipeUsed<0?"влево":"вправо"));return;
                    }
                    if(!menuTried){AccessibilityNodeInfo menu=ui.control(MENU);
                        if(menu!=null){tap(menu);menuTried=true;swipeUsed=0;action("Нажал меню");return;}}
                    break;
                case HISTORY_LIST:
                case SEARCH_RESULT:
                    boolean inSearch=phase==SEARCH_RESULT&&(ui.searchEdit()!=null&&NativeUi.same(NativeUi.value(ui.searchEdit()),target)||ui.composer(HINT)==null);
                    if(drawer||inSearch){
                        List<AccessibilityNodeInfo> matches=ui.title(target);
                        if(matches.size()>1){finish("error","Название найдено несколько раз. Переименуйте целевой чат.");return;}
                        if(matches.size()==1){tap(matches.get(0));chatSelected=true;advance(CHAT_OPEN,"Нажал строку нужного чата");return;}
                        if(phase==HISTORY_LIST){AccessibilityNodeInfo s=ui.control(SEARCH);
                            if(s!=null){tap(s);advance(SEARCH_INPUT,"Открываю поиск по чатам");return;}
                            if(ui.searchEdit()!=null){advance(SEARCH_INPUT,"Заполняю поиск");return;}
                            if(scrolls<7){vertical(ui.screen,.30f,.82f,.32f);scrolls++;action("Прокручиваю список чатов");return;}
                        }
                    }
                    break;
                case SEARCH_INPUT:{
                    AccessibilityNodeInfo s=ui.searchEdit();
                    if(s!=null){if(NativeUi.same(NativeUi.value(s),target)){advance(SEARCH_RESULT,"Ищу точное совпадение названия");return;}type(s,target,pkg,true);}
                    break;
                }
                case CHAT_OPEN:{
                    AccessibilityNodeInfo c=ui.composer(HINT);
                    if(chatSelected&&!drawer&&c!=null&&now-changed>1000){
                        if(test){finish("test_ok","Чат открыт: "+target+" · ничего не отправлено");return;}
                        if(!empty(c)){finish("error","В выбранном чате есть черновик. Не заменяю его.");return;}
                        if(ui.controls(REMOVE)>0){finish("error","В чате уже есть вложение. Не заменяю его.");return;}
                        advance(PLUS,"Нужный чат открыт · нажимаю «+»");return;
                    }
                    break;
                }
                case PLUS:{
                    AccessibilityNodeInfo c=ui.composer(HINT);
                    if(c!=null&&!drawer&&empty(c)){
                        AccessibilityNodeInfo a=ui.control(ADD);
                        if(a==null&&!plusFallbackTried){a=ui.attachmentFallback(c);plusFallbackTried=true;}
                        if(a!=null){tap(a);advance(FILE_MENU,"Нажал «+» · выбираю файлы");return;}
                    }
                    break;
                }
                case FILE_MENU:{
                    AccessibilityNodeInfo files=ui.control(FILES);
                    if(files!=null){tap(files);advance(PICKER,"Нажал «Файлы» · жду проводник");return;}
                    break;
                }
                case FILE_SELECTED:{
                    if(fileSelected&&!drawer&&verifiedAttachment(ui)){
                        advance(WRITE,"WAV прикреплён · заполняю поручение");return;
                    }
                    break;
                }
                case WRITE:{
                    AccessibilityNodeInfo c=ui.composer(HINT);
                    if(!drawer&&verifiedAttachment(ui)&&c!=null){
                        if(NativeUi.same(NativeUi.value(c),prompt)){advance(VERIFY,"Текст и WAV проверены · жду отправку");return;}
                        if(!empty(c)){finish("error","В поле появился другой текст. Не заменяю черновик.");return;}
                        type(c,prompt,pkg,false);
                    }
                    break;
                }
                case VERIFY:{
                    AccessibilityNodeInfo c=ui.composer(HINT);
                    if(!drawer&&NativeUiRules.sendAllowed(c!=null&&NativeUi.same(NativeUi.value(c),prompt),verifiedAttachment(ui),chatSelected,sendIssued)){
                        AccessibilityNodeInfo send=ui.control(SEND);
                        if(send!=null&&now-changed>1200){
                            // Durable ambiguity boundary before ONE physical tap, never repeated automatically.
                            store.state(id,"sending","Подтверждены вложение и текст · нажимаю отправку");
                            sendIssued=true;phase=SENT_CLICK;changed=now;progress="Подтверждаю отправку";
                            tap(send);action("Одно касание «Отправить»");return;
                        }
                    }
                    break;
                }
                case SENT_CLICK:{
                    AccessibilityNodeInfo c=ui.composer(HINT);
                    if((c==null||empty(c))&&!drawer&&ChatDispatch.hasMarker(r,id,0)){
                        finish("sent","Сообщение обнаружено в выбранном чате; выполнение поручено ChatGPT");return;
                    }
                    break;
                }
                default:break;
            }
        }finally{r.recycle();}
        schedule(650);
    }
    private void filePicker(NativeUi ui,long now)throws Exception{
        if(phase==FILE_MENU)advance(PICKER,"Проводник открыт · ищу оригинальный WAV");
        if(phase==FILE_SELECTED&&fileSelected){
            if(!confirmFileTried&&ui.attached(filename)){
                AccessibilityNodeInfo open=ui.control(OPEN);
                if(open!=null){tap(open);confirmFileTried=true;action("Подтверждаю выбранный WAV");return;}
            }
            schedule(650);return;
        }
        if(phase!=PICKER){schedule(650);return;}
        AccessibilityNodeInfo file=ui.file(filename);
        if(file!=null){tap(file);fileSelected=true;advance(FILE_SELECTED,"Нажал точный WAV: "+filename);return;}
        // Our read-only DocumentsProvider holds only the current authorized WAV.
        if(!providerTried){
            AccessibilityNodeInfo root=ui.control(new String[]{NativeRecordingProvider.TITLE,"VoiceFlow • запись","VoiceFlow запись"});
            if(root!=null){tap(root);providerTried=true;action("Открываю VoiceFlow в проводнике");return;}
        }
        if(!rootsTried){
            AccessibilityNodeInfo roots=ui.control(ROOTS);
            if(roots!=null){tap(roots);rootsTried=true;action("Открываю места хранения");return;}
            if(now-changed>2000){horizontal(ui.screen,1);rootsTried=true;action("Свайп по боковой панели проводника");return;}
        }
        if(!downloadsTried){
            AccessibilityNodeInfo d=ui.control(DOWNLOADS);
            if(d!=null){tap(d);downloadsTried=true;action("Открываю Загрузки");return;}
        }
        if(!folderTried){
            AccessibilityNodeInfo d=ui.control(new String[]{"VoiceFlow"});
            if(d!=null){tap(d);folderTried=true;action("Открываю папку VoiceFlow");return;}
        }
        if(!docSearchTried){
            AccessibilityNodeInfo s=ui.control(DOC_SEARCH);
            if(s!=null){tap(s);docSearchTried=true;action("Открываю поиск файла");return;}
        }
        if(docSearchTried&&!docQuerySet){
            AccessibilityNodeInfo e=ui.searchEdit();
            if(e!=null){
                if(NativeUi.same(NativeUi.value(e),filename)){docQuerySet=true;action("Поиск по точному имени WAV");return;}
                type(e,filename,String.valueOf(ui.root.getPackageName()),true);
            }
        }
        schedule(650);
    }
    private static boolean drawer(NativeUi ui){
        boolean search=ui.has(SEARCH)||ui.searchEdit()!=null&&NativeUi.control(ui.searchEdit(),SEARCH);
        return search&&(ui.has(NEW_CHAT)||ui.has(HISTORY)||ui.has(LIBRARY))||ui.has(NEW_CHAT)&&ui.has(HISTORY);
    }
    private boolean verifiedAttachment(NativeUi ui){
        // Exact or uniquely truncated filename, or a single new attachment chip after the exact
        // file was physically selected from a system picker and empty draft was verified.
        return fileSelected&&(ui.attached(filename)||ui.controls(REMOVE)==1);
    }
    private static boolean empty(AccessibilityNodeInfo c){return NativeUi.value(c).trim().isEmpty()||c.isShowingHintText()&&NativeUi.control(c,HINT);}
    private void type(AccessibilityNodeInfo n,String text,String pkg,boolean replaceSearch)throws Exception{
        long now=SystemClock.elapsedRealtime();
        if(now-lastInput<1100){schedule(500);return;}
        if(inputAttempts>=5)throw new IllegalStateException("Поле ввода не приняло текст");
        inputAttempts++;lastInput=now;
        if(!replaceSearch&&!empty(n)&&!NativeUi.same(NativeUi.value(n),text))throw new IllegalStateException("Черновик изменён");
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);
        if(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)){action("Ввожу текст в проверенное поле");return;}
        if(Build.VERSION.SDK_INT>=33&&n.isFocused()&&(empty(n)||replaceSearch)){
            android.accessibilityservice.InputMethod im=getInputMethod();
            if(im!=null&&im.getCurrentInputEditorInfo()!=null&&pkg.equals(im.getCurrentInputEditorInfo().packageName)&&im.getCurrentInputConnection()!=null){
                if(replaceSearch&&!NativeUi.value(n).isEmpty()){
                    im.getCurrentInputConnection().setSelection(0,NativeUi.value(n).length());
                }
                im.getCurrentInputConnection().commitText(text,1,null);action("Ввожу текст через клавиатуру Android");return;
            }
        }
        tap(n);action("Фокусирую поле ввода");
    }
    private void tap(AccessibilityNodeInfo n)throws Exception{
        Rect b=NativeUi.bounds(n);
        if(b.isEmpty())throw new IllegalStateException("Кнопка вне экрана");
        Path p=new Path();p.moveTo(b.exactCenterX(),b.exactCenterY());
        if(!dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,85)).build(),null,null)
            && !n.performAction(AccessibilityNodeInfo.ACTION_CLICK))throw new IllegalStateException("Android не принял касание");
        actionAt=SystemClock.elapsedRealtime();
    }
    private void horizontal(Rect b,int direction)throws Exception{
        float y=b.top+b.height()*.39f,x1=b.left+b.width()*(direction<0?.84f:.08f),x2=b.left+b.width()*(direction<0?.13f:.86f);
        swipe(x1,y,x2,y);
    }
    private void vertical(Rect b,float x,float from,float to)throws Exception{swipe(b.left+b.width()*x,b.top+b.height()*from,b.left+b.width()*x,b.top+b.height()*to);}
    private void swipe(float a,float b,float c,float d)throws Exception{
        Path p=new Path();p.moveTo(a,b);p.lineTo(c,d);
        if(!dispatchGesture(new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,430)).build(),null,null))
            throw new IllegalStateException("Android не разрешил свайп; включите специальный доступ заново");
        actionAt=SystemClock.elapsedRealtime()+430;
    }
    private void action(String s){trace=(trace+"\n"+s).trim();if(trace.length()>1600)trace=trace.substring(trace.length()-1600);actionAt=Math.max(actionAt,SystemClock.elapsedRealtime());schedule(850);}
    private void advance(int next,String s)throws Exception{phase=next;changed=SystemClock.elapsedRealtime();inputAttempts=0;lastInput=0;report(s);action(s);}
    private void report(String s)throws Exception{progress=s;if(test)store.status(s);else store.state(id,"queued",s);}
    private void reset(){job=null;test=false;id=target=filename=prompt=null;phase=0;h.removeCallbacks(poll);}
    private void finish(String state,String detail){
        String done=id;boolean wasTest=test;reset();
        try{
            if(wasTest){store.status(detail);Toast.makeText(this,detail,Toast.LENGTH_LONG).show();}
            else if(done!=null){
                store.state(done,state,detail);Notifications.event(this,39,"VoiceFlow · "+("sent".equals(state)?"отправлено":"проверьте запись"),detail,
                  PendingIntent.getActivity(this,390,new Intent(this,NativeAudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
            }
        }catch(Exception ignored){}
    }
}
