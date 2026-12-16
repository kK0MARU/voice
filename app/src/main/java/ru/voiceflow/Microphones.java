package ru.voiceflow;

import android.media.*;
import android.os.Build;
import java.util.*;

final class Microphones {
    static String key(AudioDeviceInfo d){return d.getType()+"|"+d.getProductName()+"|"+(Build.VERSION.SDK_INT>=28?d.getAddress():"");}
    static String label(AudioDeviceInfo d){
        String type;
        switch(d.getType()){
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:type="Встроенный";break;
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:type="Проводной";break;
            case AudioDeviceInfo.TYPE_USB_DEVICE:case AudioDeviceInfo.TYPE_USB_HEADSET:case AudioDeviceInfo.TYPE_USB_ACCESSORY:type="USB";break;
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:case AudioDeviceInfo.TYPE_BLE_HEADSET:type="Bluetooth";break;
            default:type="Аудиовход "+d.getType();
        }
        return type+" · "+d.getProductName();
    }
    static boolean bt(AudioDeviceInfo d){return d!=null&&(d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO||d.getType()==AudioDeviceInfo.TYPE_BLE_HEADSET);}
    static AudioDeviceInfo find(AudioManager am,String key){
        if(key.isEmpty())return null;
        for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS))if(key.equals(key(d)))return d;
        throw new IllegalStateException("Выбранный микрофон не подключён");
    }
    static boolean matches(AudioDeviceInfo wanted,AudioDeviceInfo actual){return actual!=null&&(wanted==null||key(wanted).equals(key(actual)));}
    static boolean communication(AudioManager am,AudioDeviceInfo input){
        if(!bt(input)||Build.VERSION.SDK_INT<31)return false;
        for(AudioDeviceInfo o:am.getAvailableCommunicationDevices()){
            if(o.getType()==input.getType() && (o.getAddress().equals(input.getAddress())||String.valueOf(o.getProductName()).equals(String.valueOf(input.getProductName()))))
                return am.setCommunicationDevice(o);
        }
        return false;
    }
}
