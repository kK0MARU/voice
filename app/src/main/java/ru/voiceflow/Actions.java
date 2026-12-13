package ru.voiceflow;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.camera2.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;

final class Actions {
    static final String[] IDS={"torch_on","torch_off","volume_up","volume_down","volume_mute","volume_unmute","volume_max","vibrate","wifi","bluetooth","settings","wifi_on","wifi_off","bt_on","bt_off","data_on","data_off","internet_on","internet_off"};
    static final String[] LABELS={"Включить фонарик","Выключить фонарик","Громкость +","Громкость −","Отключить звук медиа","Включить звук медиа","Максимальная громкость медиа","Вибрация","Настройки Wi-Fi","Настройки Bluetooth","Настройки телефона","Включить Wi-Fi","Выключить Wi-Fi","Включить Bluetooth","Выключить Bluetooth","Включить мобильный интернет","Выключить мобильный интернет","Включить весь интернет (Wi-Fi и данные)","Выключить весь интернет (Wi-Fi и данные)"};
    static String label(Context c,String id) {
        for(int i=0;i<IDS.length;i++) if(IDS[i].equals(id)) return LABELS[i];
        if(id.startsWith("app:")) {
            try { return "Открыть "+c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(id.substring(4),0)); }
            catch(Exception e) { return "Открыть "+id.substring(4); }
        }
        return "Неизвестное действие";
    }
    static String run(Context c, String action, boolean fromScreen) throws Exception {
        if(ControlService.isNetworkAction(action)) {
            ControlService service=ControlService.require();
            service.network(action);
            return "Выполняю: "+label(c,action);
        }
        if(action.startsWith("torch_")) {
            if(c.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) throw new SecurityException("Разрешите доступ к камере для фонарика");
            CameraManager cm=c.getSystemService(CameraManager.class); String selected=null;
            for(String id:cm.getCameraIdList()) {
                CameraCharacteristics cc=cm.getCameraCharacteristics(id);
                if(Boolean.TRUE.equals(cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    if(selected==null) selected=id;
                    if(Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(cc.get(CameraCharacteristics.LENS_FACING))) {selected=id;break;}
                }
            }
            if(selected==null) throw new IllegalStateException("Фонарик не найден");
            if(!action.equals("torch_on")&&!action.equals("torch_off")) throw new IllegalArgumentException("Неизвестное действие");
            cm.setTorchMode(selected,action.equals("torch_on"));
            return label(c,action);
        }
        AudioManager a=c.getSystemService(AudioManager.class);
        switch(action) {
            case "volume_up": a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,0); break;
            case "volume_down": a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,0); break;
            case "volume_mute": a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_MUTE,0); break;
            case "volume_unmute": a.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_UNMUTE,0); break;
            case "volume_max": a.setStreamVolume(AudioManager.STREAM_MUSIC,a.getStreamMaxVolume(AudioManager.STREAM_MUSIC),0); break;
            case "vibrate":
                Vibrator v=c.getSystemService(Vibrator.class); if(v==null||!v.hasVibrator()) throw new IllegalStateException("Вибромотор недоступен");
                v.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE)); break;
            default:
                Intent i;
                switch(action) {
                    case "wifi": i=new Intent(Settings.ACTION_WIFI_SETTINGS);break;
                    case "bluetooth": i=new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);break;
                    case "settings": i=new Intent(Settings.ACTION_SETTINGS);break;
                    default: if(!action.startsWith("app:")) throw new IllegalArgumentException("Неизвестное действие");
                        i=c.getPackageManager().getLaunchIntentForPackage(action.substring(4));
                        if(i==null) throw new IllegalStateException("Приложение не установлено или недоступно");
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if(fromScreen) c.startActivity(i);
                else ControlService.require().launch(i);
        }
        return label(c,action);
    }
}
