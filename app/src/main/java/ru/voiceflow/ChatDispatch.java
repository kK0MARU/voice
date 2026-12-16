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
    private int phase; // 0 navigation, 1 compose, 2 verify typed text, 3 click issued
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
            if(!unlocked()||!internet()||svc.networkBusy()){schedule(10000);return;}
            target=SessionRules.chatUrl(next.optString("url"));prompt=SessionStore.prompt(next);
            if(target==null||prompt.length()>SessionRules.LIMIT+300){store.state(SessionStore.id(next),"error","Неверная ссылка или слишком длинный текст");schedule(2000);return;}
            job=next;phase=0;started=phaseAt=now;
            Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(target)).setPackage(CHROME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try{svc.startActivity(i);}catch(Exception e){finish("error","Установите и настройте Google Chrome");return;}
            schedule(750);return;
        }
        if(!store.auto()||!unlocked()||!internet()){
            finish(phase==3?"uncertain":phase>=2?"error":"queued",phase==3?"Проверьте чат: отправка могла состояться":phase>=2?"Отправка прервана, проверьте черновик":"Ожидает разблокировки и интернета");return;
        }
        JSONObject live=store.get(SessionStore.id(job));
        if(phase<3&&(live==null||!"queued".equals(live.optString("state")))){job=null;phase=0;target=prompt=null;schedule(1800);return;}
        if(now-started>45000 || phase==3&&now-phaseAt>18000){
            finish(phase==3?"uncertain":"error",phase==3?"Нажатие выполнено, но подтверждение не получено. Проверьте чат.":"Не найден подтверждённый адрес, поле сообщения или кнопка отправки. Войдите в ChatGPT в Chrome; проверьте черновик.");return;
        }
        AccessibilityNodeInfo root=svc.getRootInActiveWindow();
        if(root==null){schedule(700);return;}
        try{
            if(!CHROME.equals(String.valueOf(root.getPackageName()))||!target.equals(visibleUrl(root))){if(phase>=2){finish(phase==3?"uncertain":"error","Нужный чат больше не виден; повторной отправки не будет");return;}schedule(700);return;}
            if(phase==0){phase=1;phaseAt=now;schedule(700);return;}
            AccessibilityNodeInfo composer=unique(root,true);
            if(phase==1){
                if(composer==null){schedule(600);return;}
                
                if(!emptyComposer(composer)){finish("error","В целевом чате уже есть черновик; VoiceFlow не будет его заменять");return;}
                if(prompt.isEmpty()){finish("error","Пустой запрос");return;}
                Bundle data=new Bundle();data.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,prompt);
                if(!composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,data)){finish("error","Chrome не разрешил безопасно заполнить поле сообщения");return;}
                phase=2;phaseAt=now;schedule(500);return;
            }
            if(phase==2){
                if(composer==null || !canonical(prompt).equals(canonical(value(composer)))){if(now-phaseAt>7000){finish("error","Не удалось подтвердить точный текст в поле сообщения");return;}schedule(500);return;}
                AccessibilityNodeInfo send=unique(root,false);
                if(send==null){schedule(600);return;}
                // Crash boundary: persist ambiguity BEFORE the only send click.
                store.state(SessionStore.id(job),"sending","Нажатие кнопки отправки; ожидается подтверждение");
                phase=3;phaseAt=now;
                if(!send.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish("uncertain","Кнопка не подтвердила нажатие; проверьте чат");return;}
                schedule(600);return;
            }
            if(phase==3&&composer!=null&&emptyComposer(composer)&&hasMarker(root,"VoiceFlow · ID "+SessionStore.id(job),0)){
                finish("sent","Сообщение обнаружено в выбранном чате");return;
            }
        }finally{root.recycle();}
        schedule(650);
    }
    private void finish(String state,String detail){
        JSONObject x=job;job=null;phase=0;target=prompt=null;
        if(x!=null){try{if(store.get(SessionStore.id(x))!=null)store.state(SessionStore.id(x),state,detail);}catch(Exception ignored){}
            if(!"queued".equals(state))Notifications.event(svc,14,"VoiceFlow · "+x.optString("alias"),detail,Notifications.main(svc));}
        schedule("queued".equals(state)?10000:1800);
    }
    private static String value(AccessibilityNodeInfo n){CharSequence t=n.getText();return t==null?"":t.toString();}
    private static String canonical(String s){return s.replace("\r\n","\n").replace('\u00a0',' ').trim();}
    private static String visibleUrl(AccessibilityNodeInfo root){
        for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByViewId(CHROME+":id/url_bar"))if(n.isVisibleToUser()){String u=SessionRules.chatUrl(value(n));if(u!=null)return u;}
        return null;
    }
    private static String label(CharSequence t){return t==null?"":t.toString().trim().toLowerCase(Locale.ROOT);}
    private static final Set<String> COMPOSER=new HashSet<>(Arrays.asList("ask anything","message chatgpt","ask chatgpt","спросите что угодно","спросить что угодно","сообщение chatgpt","напишите сообщение","напишите chatgpt","введите сообщение"));
    private static final Set<String> SEND=new HashSet<>(Arrays.asList("send prompt","send message","send","отправить","отправить сообщение","отправить запрос"));
    private static boolean emptyComposer(AccessibilityNodeInfo n){
        String s=value(n).trim();
        return s.isEmpty() || (n.isShowingHintText() && COMPOSER.contains(label(s)));
    }
    private static AccessibilityNodeInfo unique(AccessibilityNodeInfo root,boolean edit){List<AccessibilityNodeInfo> a=new ArrayList<>();collect(root,edit,a,0);return a.size()==1?a.get(0):null;}
    private static void collect(AccessibilityNodeInfo n,boolean edit,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>42||out.size()>1)return;
        String id=label(n.getViewIdResourceName()),desc=label(n.getContentDescription()),text=label(n.getText()),hint=label(n.getHintText());
        boolean match;
        if(edit)match=n.isEditable()&&(id.endsWith("prompt-textarea")||COMPOSER.contains(desc)||COMPOSER.contains(hint)||n.isShowingHintText()&&COMPOSER.contains(text));
        else match=n.isClickable()&&(id.endsWith("send-button")||id.endsWith("composer-submit-button")||SEND.contains(desc)||SEND.contains(text));
        if(match&&n.isEnabled()&&n.isVisibleToUser()){out.add(n);return;}
        for(int i=0;i<n.getChildCount();i++)collect(n.getChild(i),edit,out,d+1);
    }
    private static boolean hasMarker(AccessibilityNodeInfo n,String marker,int d){
        if(n==null||d>42)return false;
        if(!n.isEditable()&&value(n).contains(marker))return true;
        for(int i=0;i<n.getChildCount();i++)if(hasMarker(n.getChild(i),marker,d+1))return true;
        return false;
    }
}
