package ru.voiceflow;

import android.app.KeyguardManager;
import android.content.*;
import android.net.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import org.json.JSONObject;

/**
 * User-authorized UI delivery, only to the exact private chat URL in Chrome.
 * No token/cookie harvesting, no hidden endpoint, no re-send after an ambiguous click.
 */
final class ChatDispatch {
    static final String CHROME="com.android.chrome";
    private final ControlService svc;
    private final SessionStore store;
    private final Handler h=new Handler(Looper.getMainLooper());
    private JSONObject job;
    private String target,prompt;
    private int phase; // 0 navigation, 1 compose, 2 verify typed text, 3 click issued, 4 fallback input focus
    private boolean fallback;
    private String progress="";
    private long started,phaseAt;
    private boolean closed;
    ChatDispatch(ControlService s){svc=s;store=new SessionStore(s);}
    boolean busy(){return job!=null;}
    void kick(){if(closed)return;h.removeCallbacks(poll);h.post(poll);}
    void close(){closed=true;h.removeCallbacks(poll);if(job!=null)finish(phase==3?"uncertain":"error","Автоматизация остановлена");}
    private final Runnable poll=()->{try{step();}catch(Exception e){if(job!=null)finish(phase==3?"uncertain":"error","Ошибка интерфейса: "+e.getClass().getSimpleName());else schedule(15000);}};
    private void schedule(long ms){if(!closed){h.removeCallbacks(poll);h.postDelayed(poll,ms);}}
    private boolean unlocked(){return svc.getSystemService(PowerManager.class).isInteractive()&&!svc.getSystemService(KeyguardManager.class).isKeyguardLocked();}
    private boolean internet(){ConnectivityManager cm=svc.getSystemService(ConnectivityManager.class);Network n=cm.getActiveNetwork();NetworkCapabilities cap=n==null?null:cm.getNetworkCapabilities(n);return cap!=null&&cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);}
    private void step()throws Exception{
        if(closed)return;
        long now=SystemClock.elapsedRealtime();
        if(job==null){
            if(!store.auto())return;
            JSONObject next=store.queued();if(next==null)return;
            if(!unlocked()||!internet()||svc.networkBusy()||svc.directBusy()||VoiceService.sessionActive){
                String why=!unlocked()?"Ожидает разблокировки":!internet()?"Ожидает интернет":"Ожидает завершения другой команды";
                if(!why.equals(next.optString("detail")))store.state(SessionStore.id(next),"queued",why);
                schedule(5000);return;
            }
            target=SessionRules.chatUrl(next.optString("url"));prompt=SessionStore.prompt(next);
            if(target==null||prompt.length()>SessionRules.LIMIT+300){store.state(SessionStore.id(next),"error","Неверная ссылка или слишком длинный текст");schedule(2000);return;}
            job=next;phase=0;fallback=false;started=phaseAt=now;progress="";progress("Открываю выбранный чат");
            Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(target)).setPackage(CHROME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try{svc.startActivity(i);}catch(Exception e){finish("error","Установите и настройте Google Chrome");return;}
            schedule(750);return;
        }
        if(!store.auto()||!unlocked()||!internet()){
            finish(phase==3?"uncertain":phase>=2?"error":"queued",phase==3?"Проверьте чат: отправка могла состояться":phase>=2?"Отправка прервана, проверьте черновик":"Ожидает разблокировки и интернета");return;
        }
        JSONObject live=store.get(SessionStore.id(job));
        if(phase<3&&(live==null||!"queued".equals(live.optString("state")))){job=null;phase=0;target=prompt=null;schedule(1800);return;}
        if(now-started>65000 || phase==3&&now-phaseAt>22000){
            finish(phase==3?"uncertain":"error",phase==3?"Нажатие выполнено, но подтверждение не получено. Проверьте чат.":"Не удалось завершить отправку. Последний этап: "+progress+". Проверьте Chrome и черновик.");return;
        }
        AccessibilityNodeInfo root=svc.getRootInActiveWindow();
        if(root==null){schedule(700);return;}
        try{
            if(!CHROME.equals(String.valueOf(root.getPackageName()))||!target.equals(visibleUrl(root))){if(phase>=2){finish(phase==3?"uncertain":"error","Нужный чат больше не виден; повторной отправки не будет");return;}schedule(700);return;}
            if(phase==0){phase=1;phaseAt=now;progress("Адрес чата подтверждён; жду поле сообщения");schedule(2000);return;}
            AccessibilityNodeInfo composer=unique(root,true);
            if(phase==1){
                if(composer==null){schedule(600);return;}
                
                if(!emptyComposer(composer)){finish("error","В целевом чате уже есть черновик; VoiceFlow не будет его заменять");return;}
                if(prompt.isEmpty()){finish("error","Пустой запрос");return;}
                progress("Заполняю поле сообщения");
                Bundle data=new Bundle();data.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,prompt);
                if(!composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,data)){if(!startFallback(composer,now)){finish("error","Chrome не разрешил заполнить поле сообщения");return;}schedule(600);return;}
                phase=2;phaseAt=now;schedule(600);return;
            }
            if(phase==4){
                if(composer!=null&&canonical(prompt).equals(canonical(value(composer)))){phase=2;phaseAt=now;schedule(300);return;}
                if(composer!=null&&!emptyComposer(composer)){finish("error","В поле появился другой текст; отправка остановлена");return;}
                if(composer!=null&&composer.isFocused()&&Build.VERSION.SDK_INT>=33){
                    android.accessibilityservice.InputMethod im=svc.getInputMethod();
                    if(im!=null&&im.getCurrentInputEditorInfo()!=null&&CHROME.equals(im.getCurrentInputEditorInfo().packageName)&&im.getCurrentInputConnection()!=null){
                        im.getCurrentInputConnection().commitText(prompt,1,null);phase=2;phaseAt=now;schedule(650);return;
                    }
                }
                if(now-phaseAt>6000){finish("error","Chrome не предоставил доступ к полю ввода");return;}
                schedule(450);return;
            }
            if(phase==2){
                if(composer==null || !canonical(prompt).equals(canonical(value(composer)))){
                    if(now-phaseAt>1200&&composer!=null&&emptyComposer(composer)&&!fallback&&startFallback(composer,now)){schedule(500);return;}
                    if(now-phaseAt>8000){finish("error","Не удалось подтвердить текст в поле сообщения");return;}schedule(500);return;
                }
                progress("Текст вставлен; жду кнопку отправки");
                AccessibilityNodeInfo send=unique(root,false);
                if(send==null){schedule(600);return;}
                // Crash boundary: persist ambiguity BEFORE the only send click.
                store.state(SessionStore.id(job),"sending","Нажатие кнопки отправки; ожидается подтверждение");
                phase=3;phaseAt=now;progress="Сообщение отправляется; проверяю чат";
                if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish("uncertain","Кнопка не подтвердила нажатие; проверьте чат");return;}
                schedule(600);return;
            }
            if(phase==3&&(composer==null||emptyComposer(composer))&&hasMarker(root,SessionStore.id(job),0)){
                finish("sent","Сообщение обнаружено в выбранном чате");return;
            }
        }finally{root.recycle();}
        schedule(650);
    }
    private void progress(String message)throws Exception{
        if(message.equals(progress))return;progress=message;
        if(job!=null&&phase!=3)store.state(SessionStore.id(job),"queued",message);
    }
    private boolean startFallback(AccessibilityNodeInfo composer,long now)throws Exception{
        if(fallback||Build.VERSION.SDK_INT<33||!emptyComposer(composer))return false;
        fallback=true;phase=4;phaseAt=now;progress("Заполняю поле через клавиатуру Android");
        return composer.isFocused()||composer.performAction(AccessibilityNodeInfo.ACTION_FOCUS)||composer.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
    private void finish(String state,String detail){
        JSONObject x=job;job=null;phase=0;target=prompt=null;
        if(x!=null){try{if(store.get(SessionStore.id(x))!=null)store.state(SessionStore.id(x),state,detail);}catch(Exception ignored){}
            if(!"queued".equals(state))Notifications.event(svc,14,"VoiceFlow · "+x.optString("alias"),detail,Notifications.main(svc));}
        schedule("queued".equals(state)?10000:1800);
    }
    static String value(AccessibilityNodeInfo n){CharSequence t=n.getText();return t==null?"":t.toString();}
    static String canonical(String s){return SessionRules.canonicalText(s);}
    static String visibleUrl(AccessibilityNodeInfo root){
        for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByViewId(CHROME+":id/url_bar"))if(n.isVisibleToUser()){String u=SessionRules.chatUrl(value(n));if(u==null&&n.getContentDescription()!=null)u=SessionRules.chatUrl(n.getContentDescription().toString());if(u!=null)return u;}
        return null;
    }
    private static String label(CharSequence t){return t==null?"":t.toString().trim().toLowerCase(Locale.ROOT);}
    private static final Set<String> COMPOSER=new HashSet<>(Arrays.asList("ask anything","message chatgpt","ask chatgpt","спросите что угодно","спросить что угодно","сообщение chatgpt","напишите сообщение","напишите chatgpt","введите сообщение","сообщение для chatgpt","спросите chatgpt","начните сообщение","чем я могу помочь","ask a question","type a message","message","сообщение"));
    private static final Set<String> SEND=new HashSet<>(Arrays.asList("send prompt","send message","send","отправить","отправить сообщение","отправить запрос","send a message","send message to chatgpt"));
    static boolean emptyComposer(AccessibilityNodeInfo n){
        String s=value(n).trim();
        return s.isEmpty() || (n.isShowingHintText() && COMPOSER.contains(label(s)));
    }
    static AccessibilityNodeInfo unique(AccessibilityNodeInfo root,boolean edit){
        List<AccessibilityNodeInfo> a=new ArrayList<>();collect(root,edit,a,0);
        if(a.size()==1)return a.get(0);
        if(!edit||!a.isEmpty())return null;
        List<AccessibilityNodeInfo> webEdits=new ArrayList<>();collectWebEdit(root,false,webEdits,0);
        return webEdits.size()==1&&composerLandmark(root,0)?webEdits.get(0):null;
    }
    private static void collectWebEdit(AccessibilityNodeInfo n,boolean web,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>42||out.size()>1)return;
        web=web||String.valueOf(n.getClassName()).equals("android.webkit.WebView");
        if(web&&n.isEditable()&&n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword()){out.add(n);return;}
        for(int i=0;i<n.getChildCount();i++)collectWebEdit(n.getChild(i),web,out,d+1);
    }
    private static boolean composerLandmark(AccessibilityNodeInfo n,int d){
        if(n==null||d>42)return false;
        String t=label(n.getContentDescription()),id=label(n.getViewIdResourceName());
        if(n.isVisibleToUser()&&(SEND.contains(t)||id.endsWith("composer-submit-button")||id.endsWith("send-button")||Arrays.asList("voice mode","start voice mode","голосовой режим","начать голосовой режим","диктовать","dictate","start dictation","начать диктовку","dictate button").contains(t)))return true;
        for(int k=0;k<n.getChildCount();k++)if(composerLandmark(n.getChild(k),d+1))return true;
        return false;
    }
    private static void collect(AccessibilityNodeInfo n,boolean edit,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>42||out.size()>1)return;
        String id=label(n.getViewIdResourceName()),desc=label(n.getContentDescription()),text=label(n.getText()),hint=label(n.getHintText());
        boolean match;
        if(edit)match=n.isEditable()&&!n.isPassword()&&(id.endsWith("prompt-textarea")||COMPOSER.contains(desc)||COMPOSER.contains(hint)||n.isShowingHintText()&&COMPOSER.contains(text));
        else match=n.isClickable()&&(id.endsWith("send-button")||id.endsWith("composer-submit-button")||SEND.contains(desc)||SEND.contains(text));
        if(match&&n.isEnabled()&&n.isVisibleToUser()){out.add(n);return;}
        for(int i=0;i<n.getChildCount();i++)collect(n.getChild(i),edit,out,d+1);
    }
    static boolean hasMarker(AccessibilityNodeInfo n,String marker,int d){
        if(n==null||d>42)return false;
        if(n.isVisibleToUser()&&!n.isEditable()&&(value(n).contains(marker)||String.valueOf(n.getContentDescription()).contains(marker)))return true;
        for(int i=0;i<n.getChildCount();i++)if(hasMarker(n.getChild(i),marker,d+1))return true;
        return false;
    }
}
