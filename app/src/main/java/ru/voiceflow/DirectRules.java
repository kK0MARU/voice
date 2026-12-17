package ru.voiceflow;

import java.util.*;
import java.util.regex.*;

/** The only voice text interpreted locally in direct mode. */
public final class DirectRules {
    public static final String[] PHRASES={"запуск","начало","конец","стоп","запуск записи","начало задачи","конец задачи","стоп записи","отправить задачи","[unk]"};
    public static String command(String raw,double confidence){
        if(raw==null||raw.contains("[unk]"))return null;
        switch(Command.normalize(raw)){
            case "запуск":case "запуск записи":return confidence>=.55?"launch":null;
            case "начало":case "начало задачи":return confidence>=.55?"begin":null;
            case "конец":case "конец задачи":return confidence>=.55?"end":null;
            case "стоп":case "стоп записи":case "отправить задачи":return confidence>=.75?"stop":null;
            default:return null;
        }
    }
    /** Remove a trailing command only when a voice command ended this exact recording. */
    public static String clean(String text,String spoken){
        String s=text==null?"":text.trim();
        if(spoken==null||spoken.isEmpty())return s;
        String n=Command.normalize(spoken);if(n.isEmpty())return s;
        StringBuilder p=new StringBuilder();for(String w:n.split(" ")){if(p.length()>0)p.append("\\s+");p.append(Pattern.quote(w));}
        Pattern tail=Pattern.compile("(?iu)(?:^|[\\s\\p{Punct}])"+p+"[\\s.!?,;:…—–]*$");
        Matcher m=tail.matcher(s);if(m.find())return s.substring(0,m.start()).trim();return s;
    }
    public static String numbered(List<String> tasks){
        StringBuilder b=new StringBuilder();int n=0;for(String t:tasks){if(t==null||t.trim().isEmpty())continue;if(b.length()>0)b.append("\n\n");b.append("Задача ").append(++n).append(".\n").append(t.trim());}return b.toString();
    }
    public static boolean exact(String a,String b){return SessionRules.canonicalText(a).equals(SessionRules.canonicalText(b));}
    public enum Phase{IDLE,OPENING,READY,STARTING,RECORDING,ENDING,CLEARING,FILLING,SENDING}
    public static boolean can(Phase p,String command){
        if("launch".equals(command))return p==Phase.IDLE;
        if("begin".equals(command))return p==Phase.READY;
        if("end".equals(command))return p==Phase.RECORDING;
        if("stop".equals(command))return p==Phase.READY||p==Phase.RECORDING;
        return false;
    }
}
