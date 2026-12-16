package ru.voiceflow;

import java.net.URI;
import java.util.*;

/** Deterministic parsing; never infer a send command from a substring of dictated content. */
public final class SessionRules {
    public static final String[] KEYS={"start","title","section","subsection","endSection","endSubsection","pause","resume","undo","finish","send"};
    public static final String[] DEFAULTS={"начать сессию для","название сессии","начать раздел","начать подраздел","закончить раздел","закончить подраздел","пауза записи","продолжить запись","отменить последнюю фразу","завершить запись","завершить и отправить"};
    public static final boolean[] ARG={true,true,true,true,false,false,false,false,false,false,false};
    public static final int LIMIT=60000;
    public static final class Hit {
        public final String key,arg;
        Hit(String key,String arg){this.key=key;this.arg=arg;}
    }
    public static Hit parse(String spoken, String[] phrases) {
        if(spoken==null || spoken.contains("[unk]"))return null;
        String s=Command.normalize(spoken);
        for(int i=0;i<KEYS.length;i++){
            String p=Command.normalize(phrases[i]);
            if(p.isEmpty())continue;
            if(ARG[i]&&s.startsWith(p+" "))return new Hit(KEYS[i],s.substring(p.length()+1));
            if(!ARG[i]&&s.equals(p))return new Hit(KEYS[i],"");
        }
        return null;
    }
    public static String chatUrl(String raw) {
        if(raw==null)return null;
        String s=raw.trim();
        if(s.startsWith("chatgpt.com/"))s="https://"+s;
        try {
            URI u=URI.create(s);
            if(!"https".equalsIgnoreCase(u.getScheme())||!"chatgpt.com".equalsIgnoreCase(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1)return null;
            String p=u.getPath();
            if(p==null || !p.matches("/(?:g/[A-Za-z0-9_-]+/)?c/[A-Za-z0-9-]{8,}/?"))return null;
            return "https://chatgpt.com"+p.replaceFirst("/$","");
        }catch(Exception e){return null;}
    }
    public static boolean validPhrases(String[] phrases) {
        if(phrases.length!=KEYS.length)return false;
        for(int i=0;i<phrases.length;i++){
            String a=Command.normalize(phrases[i]);
            if(a.length()<5||a.length()>100)return false;
            for(int j=0;j<i;j++){
                String b=Command.normalize(phrases[j]);
                if(a.equals(b)||(ARG[j]&&a.startsWith(b+" "))||(ARG[i]&&b.startsWith(a+" ")))return false;
            }
        }
        return true;
    }
    public static String heading(int depth,String title) {
        return "\n\n"+"######".substring(0,Math.max(2,Math.min(6,depth+1)))+" "+title.trim()+"\n\n";
    }
}
