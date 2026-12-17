package ru.voiceflow;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.bluetooth.BluetoothManager;
import android.content.*;
import android.content.pm.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.telephony.SubscriptionManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.*;

public final class ControlService extends AccessibilityService {
    static volatile ControlService current;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> queue=new ArrayDeque<>();
    private String action,kind,systemSettings;
    private boolean wanted,clicked,openedInternet,confirmed,usedSettings,openedTile,openedUi,busy;
    private android.graphics.Rect tileBounds;
    private long began,clickAt;
    private int failures;
    private String request;
    private ChatDispatch chat;
    private DirectController direct;
    boolean directBusy(){return direct!=null;}
    void startDirect(){
        if(direct!=null)return;
        if(busy||chat!=null&&chat.busy())throw new IllegalStateException("Дождитесь завершения предыдущей команды");
        DirectController candidate=new DirectController(this);
        try{candidate.start();direct=candidate;}catch(RuntimeException e){candidate.close();throw e;}
    }
    void directCommand(String key,String spoken){if(direct!=null)direct.command(key,spoken);}
    void endDirect(){DirectController x=direct;direct=null;if(x!=null)x.close();if(chat!=null)chat.kick();}
    private void disconnectDirect(){if(direct!=null){endDirect();stopService(new Intent(this,DirectVoiceService.class));}}

    boolean networkBusy(){return busy;}
    void kickChat(){if(chat!=null)chat.kick();}
    @Override protected void onServiceConnected(){super.onServiceConnected();
        if(Build.VERSION.SDK_INT>=33){android.accessibilityservice.AccessibilityServiceInfo info=getServiceInfo();if(info!=null){info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;setServiceInfo(info);}}
        current=this;chat=new ChatDispatch(this);chat.kick();}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { /* Only inspect system windows during an explicit command. */ }
    @Override public void onInterrupt(){disconnectDirect();if(chat!=null){chat.close();chat=new ChatDispatch(this);}cancel("Действие прервано");}
    @Override public boolean onUnbind(Intent i){disconnectDirect();if(chat!=null)chat.close();cancel(null);if(current==this)current=null;return super.onUnbind(i);}
    @Override public void onDestroy(){disconnectDirect();if(chat!=null)chat.close();cancel(null);if(current==this)current=null;super.onDestroy();}
    static ControlService require(){ControlService s=current;if(s==null)throw new IllegalStateException("Включите VoiceFlow в специальных возможностях");return s;}
    static boolean isNetworkAction(String a){return Arrays.asList("wifi_on","wifi_off","bt_on","bt_off","data_on","data_off","internet_on","internet_off").contains(a);}
    private boolean unlocked(){return getSystemService(PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked();}
    void launch(Intent i){if(!unlocked())throw new IllegalStateException("Разблокируйте экран для открытия приложения");if(busy||directBusy()||(chat!=null&&chat.busy()))throw new IllegalStateException("Дождитесь завершения сетевой команды");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);}
    void network(String a){
        if(!unlocked())throw new IllegalStateException("Разблокируйте экран для управления сетью");
        if(busy||directBusy()||(chat!=null&&chat.busy()))throw new IllegalStateException("Другая сетевая команда уже выполняется");
        if(!isNetworkAction(a))throw new IllegalArgumentException("Неизвестная команда");
        queue.clear();request=a;failures=0;busy=true;
        if(a.startsWith("internet_")){String suffix=a.endsWith("_on")?"_on":"_off";queue.add("wifi"+suffix);queue.add("data"+suffix);}
        else queue.add(a);
        h.post(this::next);
    }
    private void next(){
        action=queue.poll();
        if(action==null){busy=false;report(failures==0?"Готово: "+Actions.label(this,request):"Выполнено не полностью: "+Actions.label(this,request));return;}
        kind=action.substring(0,action.indexOf('_'));wanted=action.endsWith("_on");
        began=SystemClock.elapsedRealtime();clicked=false;openedInternet=false;confirmed=false;usedSettings=false;openedTile=false;openedUi=false;tileBounds=null;clickAt=0;systemSettings=null;
        Boolean initial=state();if(initial!=null&&initial==wanted){finish(true,Actions.label(this,action)+" — уже в нужном состоянии");return;}
        openedUi=performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);if(!openedUi)openSettings();h.postDelayed(poll,550);
    }
    private final Runnable poll=new Runnable(){@Override public void run(){try{step();}catch(Exception e){finish(false,"Ошибка управления: "+e.getMessage());}}};
    private Boolean state(){
        try{
            if(kind.equals("wifi")){
                int n=getApplicationContext().getSystemService(WifiManager.class).getWifiState();
                if(n==WifiManager.WIFI_STATE_ENABLED)return true;
                if(n==WifiManager.WIFI_STATE_DISABLED)return false;
                return null;
            }
            if(kind.equals("bt")){
                android.bluetooth.BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();
                if(a==null)return null;
                int n=a.getState();
                if(n==android.bluetooth.BluetoothAdapter.STATE_ON)return true;
                if(n==android.bluetooth.BluetoothAdapter.STATE_OFF)return false;
                return null;
            }
            TelephonyManager t=getSystemService(TelephonyManager.class);
            if(t==null)return null;
            if(Build.VERSION.SDK_INT>=26){int sub=SubscriptionManager.getDefaultDataSubscriptionId();if(sub>=0)t=t.createForSubscriptionId(sub);}
            return t.isDataEnabled();
        }catch(Exception e){return null;}
    }
    private void step(){
        if(action==null)return;
        if(!unlocked()){cancel("Экран заблокирован — действие остановлено");return;}
        long now=SystemClock.elapsedRealtime();Boolean actual=state();
        if(actual!=null&&actual==wanted){finish(true,Actions.label(this,action)+" — состояние подтверждено");return;}
        if(now-began>12500){finish(false,"Не удалось подтвердить: "+Actions.label(this,action)+". Проверьте переключатель или прошивку.");return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root!=null){
            try{
                String pkg=String.valueOf(root.getPackageName());
                if(pkg.equals("com.android.systemui")||(usedSettings&&pkg.equals(systemSettings))){
                    if(clicked){
                        if(kind.equals("data")&&!wanted&&!confirmed&&confirmMobileOff(root)){confirmed=true;clickAt=now;}
                        // Never click twice blindly. A slow toggle must be verified by the system.
                    }else{
                        boolean qs=pkg.equals("com.android.systemui");
                        AccessibilityNodeInfo control=findControl(root, !qs || openedInternet || openedTile);
                        if(control!=null && (!qs || !sameTile(control))){
                            // A radio that is transitioning must settle before another click.
                            if(actual!=null&&actual!=wanted&&control.isCheckable()&&control.isChecked()!=wanted&&click(control)){
                                clicked=true;clickAt=now;
                            }
                        }else if(qs&&!usedSettings&&!openedTile&&!openedInternet&&actual!=null&&actual!=wanted){
                            AccessibilityNodeInfo tile=findExact(root,labels());
                            if(tile!=null){
                                AccessibilityNodeInfo target=clickableAncestor(tile);
                                if(target!=null){
                                    android.graphics.Rect rect=new android.graphics.Rect();target.getBoundsInScreen(rect);
                                    if(target.performAction(AccessibilityNodeInfo.ACTION_CLICK)){openedTile=true;tileBounds=rect;clickAt=now;}
                                }
                            }else if(!kind.equals("bt")){
                                tile=findExact(root,new String[]{"интернет","internet"});
                                if(tile!=null&&click(tile)){openedInternet=true;clickAt=now;}
                            }
                        }
                    }
                }
            }finally{root.recycle();}
        }
        if(!clicked&&!usedSettings&&now-began>4200&&actual!=null&&actual!=wanted){openSettings();}
        h.postDelayed(poll,400);
    }
    private String[] labels(){
        switch(kind){
            case "wifi":return new String[]{"wi-fi","wifi","вай фай","вай-фай","wlan","использовать wi-fi","use wi-fi","включить wi-fi"};
            case "bt":return new String[]{"bluetooth","блютуз","блютус","использовать bluetooth","use bluetooth","включить bluetooth"};
            default:return new String[]{"мобильные данные","мобильный интернет","передача данных","мобильная передача данных","mobile data","cellular data","использовать мобильные данные"};
        }
    }
    private AccessibilityNodeInfo findControl(AccessibilityNodeInfo root,boolean allowLabels){
        String[] ids=kind.equals("wifi")?new String[]{"wifi_toggle","wifi_switch"}:kind.equals("bt")?new String[]{"bluetooth_toggle","bluetooth_switch"}:new String[]{"mobile_toggle","mobile_data_toggle","mobile_data_switch"};
        AccessibilityNodeInfo byId=findId(root,ids);if(byId!=null)return byId;
        // Exact labels, with an associated checkable widget. Do not select generic switches.
        return allowLabels?labeledControl(root,0):null;
    }
    private AccessibilityNodeInfo labeledControl(AccessibilityNodeInfo n,int depth){
        if(n==null||depth>32)return null;
        if(matches(n,labels())){
            if(n.isCheckable()&&n.isEnabled())return n;
            AccessibilityNodeInfo p=n;
            for(int i=0;i<3&&p!=null;i++,p=p.getParent()){
                ArrayList<AccessibilityNodeInfo> switches=new ArrayList<>();collectSwitches(p,switches,0);
                if(switches.size()==1)return switches.get(0);
                if(switches.size()>1)break;
            }
        }
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo hit=labeledControl(n.getChild(i),depth+1);if(hit!=null)return hit;}
        return null;
    }
    private void collectSwitches(AccessibilityNodeInfo n,List<AccessibilityNodeInfo> out,int d){
        if(n==null||d>4||out.size()>1)return;
        if(n.isCheckable()&&n.isEnabled()&&n.isVisibleToUser()){out.add(n);return;}
        for(int i=0;i<n.getChildCount();i++)collectSwitches(n.getChild(i),out,d+1);
    }
    private AccessibilityNodeInfo findId(AccessibilityNodeInfo root,String[] ids){
        String pkg=String.valueOf(root.getPackageName());
        for(String id:ids)for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByViewId(pkg+":id/"+id))
            if(n.isVisibleToUser()&&n.isEnabled()&&n.isCheckable())return n;
        return null;
    }
    private static boolean matches(AccessibilityNodeInfo n,String[] labels){
        if(n==null||!n.isVisibleToUser())return false;
        String t=String.valueOf(n.getText()).trim().toLowerCase(Locale.ROOT);
        String d=String.valueOf(n.getContentDescription()).trim().toLowerCase(Locale.ROOT);
        for(String l:labels)if(l.equals(t)||l.equals(d))return true;
        return false;
    }
    private AccessibilityNodeInfo findExact(AccessibilityNodeInfo root,String[] labels){return findExact(root,labels,0);}
    private AccessibilityNodeInfo findExact(AccessibilityNodeInfo n,String[] labels,int depth){
        if(n==null||depth>32)return null;if(matches(n,labels))return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo hit=findExact(n.getChild(i),labels,depth+1);if(hit!=null)return hit;}return null;
    }
    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node){
        for(int i=0;i<4&&node!=null;i++,node=node.getParent()){
            if(node.isClickable()&&node.isEnabled()&&node.isVisibleToUser())return node;
        }return null;
    }
    private boolean click(AccessibilityNodeInfo node){
        AccessibilityNodeInfo n=clickableAncestor(node);
        return n!=null&&n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
    private boolean sameTile(AccessibilityNodeInfo control){
        if(tileBounds==null)return false;
        AccessibilityNodeInfo n=clickableAncestor(control);
        if(n==null)return false;
        android.graphics.Rect r=new android.graphics.Rect();n.getBoundsInScreen(r);
        return tileBounds.equals(r);
    }
    private boolean confirmMobileOff(AccessibilityNodeInfo root){
        // Only accept the explicit mobile-data-off confirmation, not other dialogs.
        if(!containsMobileOff(root,0))return false;
        AccessibilityNodeInfo yes=findExact(root,new String[]{"выключить","отключить","turn off","disable"});
        return yes!=null&&click(yes);
    }
    private boolean containsMobileOff(AccessibilityNodeInfo n,int depth){
        if(n==null||depth>24)return false;
        String t=String.valueOf(n.getText()).toLowerCase(Locale.ROOT);
        if((t.contains("мобильн")&&(t.contains("данн")||t.contains("интернет"))&&(t.contains("выключ")||t.contains("отключ")))||
           (t.contains("mobile data")&&(t.contains("turn off")||t.contains("disable"))))return true;
        for(int i=0;i<n.getChildCount();i++)if(containsMobileOff(n.getChild(i),depth+1))return true;return false;
    }
    private void openSettings(){
        usedSettings=true;
        Intent i=new Intent(kind.equals("wifi")?Settings.ACTION_WIFI_SETTINGS:kind.equals("bt")?Settings.ACTION_BLUETOOTH_SETTINGS:Settings.ACTION_DATA_ROAMING_SETTINGS);
        ResolveInfo r=getPackageManager().resolveActivity(i,PackageManager.MATCH_DEFAULT_ONLY);
        if(r==null||r.activityInfo==null||(r.activityInfo.applicationInfo.flags&ApplicationInfo.FLAG_SYSTEM)==0)return;
        systemSettings=r.activityInfo.packageName;i.setPackage(systemSettings);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);openedUi=true;
    }
    private void finish(boolean ok,String message){
        h.removeCallbacks(poll);if(!ok)failures++;
        report(message);
        // Only dismiss System UI we opened; do not navigate unrelated apps.
        AccessibilityNodeInfo r=openedUi?getRootInActiveWindow():null;if(r!=null){try{if("com.android.systemui".equals(String.valueOf(r.getPackageName())))performGlobalAction(GLOBAL_ACTION_BACK);}finally{r.recycle();}}
        action=null;
        if(!queue.isEmpty())h.postDelayed(()->{if(action==null&&!queue.isEmpty()){if(unlocked())next();else cancel("Экран заблокирован — действие остановлено");}},650);
        else {busy=false;if(request!=null&&request.startsWith("internet_"))report(failures==0?"Готово: "+Actions.label(this,request):"Выполнено не полностью: "+Actions.label(this,request));}
    }
    private void cancel(String reason){h.removeCallbacksAndMessages(null);action=null;busy=false;queue.clear();if(reason!=null)report(reason);}
    private void report(String s){new Store(this).last(s);Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
}

