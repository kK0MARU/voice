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
    private boolean wanted,clicked,openedInternet,confirmed,usedSettings,usedBluetoothTile;
    private long began,clickAt;
    private int failures;
    private String request;
    @Override protected void onServiceConnected(){super.onServiceConnected();current=this;}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { /* Only inspect system windows during an explicit command. */ }
    @Override public void onInterrupt(){cancel("Действие прервано");}
    @Override public boolean onUnbind(Intent i){cancel(null);if(current==this)current=null;return super.onUnbind(i);}
    @Override public void onDestroy(){cancel(null);if(current==this)current=null;super.onDestroy();}
    static ControlService require(){ControlService s=current;if(s==null)throw new IllegalStateException("Включите VoiceFlow в специальных возможностях");return s;}
    static boolean isNetworkAction(String a){return Arrays.asList("wifi_on","wifi_off","bt_on","bt_off","data_on","data_off","internet_on","internet_off").contains(a);}
    private boolean unlocked(){return getSystemService(PowerManager.class).isInteractive()&&!getSystemService(KeyguardManager.class).isKeyguardLocked();}
    void launch(Intent i){if(!unlocked())throw new IllegalStateException("Разблокируйте экран для открытия приложения");if(action!=null)throw new IllegalStateException("Дождитесь завершения сетевой команды");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);}
    void network(String a){
        if(!unlocked())throw new IllegalStateException("Разблокируйте экран для управления сетью");
        if(action!=null)throw new IllegalStateException("Другая сетевая команда уже выполняется");
        if(!isNetworkAction(a))throw new IllegalArgumentException("Неизвестная команда");
        queue.clear();request=a;failures=0;
        if(a.startsWith("internet_")){String suffix=a.endsWith("_on")?"_on":"_off";queue.add("wifi"+suffix);queue.add("data"+suffix);}
        else queue.add(a);
        next();
    }
    private void next(){
        action=queue.poll();
        if(action==null){report(failures==0?"Готово: "+Actions.label(this,request):"Выполнено не полностью: "+Actions.label(this,request));return;}
        kind=action.substring(0,action.indexOf('_'));wanted=action.endsWith("_on");
        began=SystemClock.elapsedRealtime();clicked=false;openedInternet=false;confirmed=false;usedSettings=false;usedBluetoothTile=false;clickAt=0;systemSettings=null;
        if(state()!=null&&state()==wanted){finish(true,"Уже в нужном состоянии");return;}
        if(!performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)){openSettings();}h.postDelayed(poll,550);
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
                        AccessibilityNodeInfo control=findControl(root);
                        if(control!=null){
                            Boolean known=actual!=null?actual:(control.isCheckable()?control.isChecked():null);
                            if(known!=null&&known==wanted){
                                if(actual==null){finish(false,"Переключатель уже в нужном положении, но системное состояние недоступно");return;}
                            }else if(known!=null&&control.isEnabled()&&click(control)){
                                clicked=true;clickAt=now;
                            }
                        }else if(!usedSettings&&pkg.equals("com.android.systemui")){
                            if(!kind.equals("bt")&&!openedInternet){
                                AccessibilityNodeInfo tile=findExact(root,new String[]{"интернет","internet"});
                                if(tile!=null&&click(tile)){openedInternet=true;}
                            }else if(kind.equals("bt")&&!usedBluetoothTile){
                                AccessibilityNodeInfo tile=findExact(root,labels());
                                if(tile!=null&&click(tile)){usedBluetoothTile=true;clickAt=now;}
                            }
                        }
                    }
                }
            }finally{root.recycle();}
        }
        if(!clicked&&!usedSettings&&now-began>4200){openSettings();}
        h.postDelayed(poll,400);
    }
    private String[] labels(){
        switch(kind){
            case "wifi":return new String[]{"wi-fi","wifi","вай фай","вай-фай","wlan","использовать wi-fi","use wi-fi","включить wi-fi"};
            case "bt":return new String[]{"bluetooth","блютуз","блютус","использовать bluetooth","use bluetooth","включить bluetooth"};
            default:return new String[]{"мобильные данные","мобильный интернет","передача данных","мобильная передача данных","mobile data","cellular data","использовать мобильные данные"};
        }
    }
    private AccessibilityNodeInfo findControl(AccessibilityNodeInfo root){
        String[] ids=kind.equals("wifi")?new String[]{"wifi_toggle","wifi_switch"}:kind.equals("bt")?new String[]{"bluetooth_toggle","bluetooth_switch"}:new String[]{"mobile_toggle","mobile_data_toggle","mobile_data_switch"};
        AccessibilityNodeInfo byId=findId(root,ids);if(byId!=null)return byId;
        // Exact labels, with an associated checkable widget. Do not select generic switches.
        return labeledControl(root,0);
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
    private boolean click(AccessibilityNodeInfo node){
        for(int i=0;i<4&&node!=null;i++,node=node.getParent()){
            if(node.isClickable()&&node.isEnabled()&&node.isVisibleToUser())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }return false;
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
        systemSettings=r.activityInfo.packageName;i.setPackage(systemSettings);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);
    }
    private void finish(boolean ok,String message){
        h.removeCallbacks(poll);if(!ok)failures++;
        report(message);
        // Only dismiss System UI we opened; do not navigate unrelated apps.
        AccessibilityNodeInfo r=getRootInActiveWindow();if(r!=null){try{if("com.android.systemui".equals(String.valueOf(r.getPackageName())))performGlobalAction(GLOBAL_ACTION_BACK);}finally{r.recycle();}}
        action=null;
        if(!queue.isEmpty())h.postDelayed(()->{if(action==null&&!queue.isEmpty()&&unlocked())next();},650);
        else if(request!=null&&request.startsWith("internet_"))report(failures==0?"Готово: "+Actions.label(this,request):"Выполнено не полностью: "+Actions.label(this,request));
    }
    private void cancel(String reason){h.removeCallbacksAndMessages(null);action=null;queue.clear();if(reason!=null)report(reason);}
    private void report(String s){new Store(this).last(s);Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
}
