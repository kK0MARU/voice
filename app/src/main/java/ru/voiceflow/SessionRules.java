package ru.voiceflow;

import java.net.URI;
import java.util.*;

/** Commands match an entire recognized utterance, never a substring of dictated content. */
public final class SessionRules {
    public static final String[] KEYS={"launch","begin","end","stop"};
    public static final String[] DEFAULTS={"запуск","начало","конец","стоп"};
    private static final String[][] ALIASES={
        {"запуск записи","старт записи"},
        {"начало задачи","начать задачу"},
        {"конец задачи","закончить задачу"},
        {"стоп записи","остановить запись"}
    };
    public static final int LIMIT=60000;
    public static String parse(String spoken,String[] phrases){
        if(spoken==null||spoken.contains("[unk]"))return null;
        String s=Command.normalize(spoken);
        if(s.isEmpty()||!validPhrases(phrases))return null;
        for(int i=0;i<KEYS.length;i++)if(s.equals(Command.normalize(phrases[i])))return KEYS[i];
        for(int i=0;i<KEYS.length;i++)for(String a:ALIASES[i])if(s.equals(a))return KEYS[i];
        return null;
    }
    public static boolean validPhrases(String[] a){
        if(a==null||a.length!=KEYS.length)return false;
        Set<String> used=new HashSet<>();
        for(int i=0;i<a.length;i++){
            String n=Command.normalize(a[i]);
            if(n.length()<3||n.length()>100||!used.add(n))return false;
            for(int j=0;j<ALIASES.length;j++)if(j!=i)for(String alias:ALIASES[j])if(alias.equals(n))return false;
        }
        return true;
    }
    static boolean acceptCommand(String key,double confidence){
        // Independent of the phone-action threshold, which was too strict for short utterances.
        return key!=null&&confidence>=(key.equals("stop")?0.48:0.36);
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
    /** Chrome can render each markdown paragraph/newline as spaces in accessibility text. */
    static String canonicalText(String s){return s==null?"":s.replaceAll("[\\s\\u00a0\\u200b\\u2028\\u2029]+"," ").trim();}
}
