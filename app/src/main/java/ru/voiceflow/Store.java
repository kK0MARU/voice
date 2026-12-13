package ru.voiceflow;

import android.content.*;
import org.json.*;
import java.util.*;

final class Store {
    private final SharedPreferences p;
    Store(Context c) { p = c.getSharedPreferences("voiceflow_v1", Context.MODE_PRIVATE); }
    synchronized List<Command> commands() {
        String raw = p.getString("commands", null);
        if (raw == null) {
            List<Command> initial = Arrays.asList(
                new Command("light-on", "Включить фонарик", "torch_on", Arrays.asList("ниче не видно", "ничего не видно", "включи фонарик"), true),
                new Command("light-off", "Выключить фонарик", "torch_off", Arrays.asList("выключи фонарик", "свет не нужен"), true));
            List<Command> out=new ArrayList<>(initial); addNetworkDefaults(out); save(out); p.edit().putBoolean("network_defaults_v11",true).commit(); return out;
        }
        List<Command> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(raw);
            for (int i=0;i<a.length();i++) {
                JSONObject j = a.getJSONObject(i); JSONArray ps = j.getJSONArray("phrases");
                List<String> phrases = new ArrayList<>();
                for(int k=0;k<ps.length();k++) phrases.add(ps.getString(k));
                out.add(new Command(j.getString("id"), j.getString("name"), j.getString("action"), phrases, j.optBoolean("enabled", true)));
            }
        } catch (JSONException e) { throw new IllegalStateException("Ошибка сохранённых команд", e); }
        if(!p.getBoolean("network_defaults_v11",false)){addNetworkDefaults(out);save(out);p.edit().putBoolean("network_defaults_v11",true).commit();}
        return out;
    }
    private void addNetworkDefaults(List<Command> out){
        String[][] defaults={{"wifi_on","Включить Wi-Fi","включи вай фай","включи вайфай"},{"wifi_off","Выключить Wi-Fi","выключи вай фай","выключи вайфай"},{"bt_on","Включить Bluetooth","включи блютуз","включи блютус"},{"bt_off","Выключить Bluetooth","выключи блютуз","выключи блютус"},{"data_on","Включить мобильный интернет","включи мобильный интернет","включи мобильные данные"},{"data_off","Выключить мобильный интернет","выключи мобильный интернет","выключи мобильные данные"},{"internet_on","Включить весь интернет","включи интернет"},{"internet_off","Выключить весь интернет","выключи интернет"}};
        for(String[] d:defaults){if(out.stream().anyMatch(c->c.action.equals(d[0])))continue;List<String> ps=new ArrayList<>();for(int k=2;k<d.length;k++)if(Command.duplicate(out,"",Collections.singletonList(d[k]))==null)ps.add(d[k]);if(!ps.isEmpty())out.add(new Command("v11-"+d[0],d[1],d[0],ps,true));}
    }
    synchronized void save(List<Command> cs) {
        JSONArray a = new JSONArray();
        try {
            for(Command c: cs) a.put(new JSONObject().put("id",c.id).put("name",c.name).put("action",c.action).put("phrases",new JSONArray(c.phrases)).put("enabled",c.enabled));
        } catch(JSONException e) { throw new IllegalStateException(e); }
        if (!p.edit().putString("commands",a.toString()).commit()) throw new IllegalStateException("Не удалось сохранить команды");
    }
    boolean keepAwake() { return p.getBoolean("awake",true); }
    void keepAwake(boolean b) { p.edit().putBoolean("awake",b).apply(); }
    boolean wanted() { return p.getBoolean("wanted",false); }
    void wanted(boolean b) { p.edit().putBoolean("wanted",b).commit(); }
    int threshold() { return p.getInt("threshold",65); }
    void threshold(int n) { p.edit().putInt("threshold",n).apply(); }
    String last() { return p.getString("last", "Пока нет действий"); }
    void last(String s) { p.edit().putString("last",s).apply(); }
}
