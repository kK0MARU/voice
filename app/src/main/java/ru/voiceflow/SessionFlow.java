package ru.voiceflow;

import java.util.*;

/** Pure, deterministic state machine; task content is independent of audio recording. */
public final class SessionFlow {
    private final List<String> tasks=new ArrayList<>();
    private boolean active;
    private StringBuilder current;
    public boolean active(){return active;}
    public boolean taskOpen(){return current!=null;}
    public int count(){return tasks.size()+(current!=null&&current.length()>0?1:0);}
    public int currentNumber(){return tasks.size()+1;}
    public boolean launch(){if(active)return false;tasks.clear();current=null;active=true;return true;}
    public boolean begin(){if(!active||current!=null)return false;current=new StringBuilder();return true;}
    public boolean end(){if(!active||current==null)return false;complete();return true;}
    public boolean stop(){if(!active)return false;if(current!=null)complete();active=false;return true;}
    private void complete(){String t=current.toString().trim();if(!t.isEmpty())tasks.add(t);current=null;}
    public boolean dictate(String raw){
        if(!active||current==null||raw==null)return false;
        String t=raw.trim();if(t.isEmpty())return false;
        if(numberedBody().length()+t.length()+32>SessionRules.LIMIT)throw new IllegalStateException("Достигнут лимит текста сессии");
        if(current.length()>0)current.append(' ');current.append(t);return true;
    }
    public String numberedBody(){
        StringBuilder out=new StringBuilder();int n=0;
        for(String t:tasks){if(out.length()>0)out.append("\n\n");out.append("Задача ").append(++n).append(".\n").append(t);}
        if(current!=null&&current.length()>0){if(out.length()>0)out.append("\n\n");out.append("Задача ").append(++n).append(".\n").append(current);}
        return out.toString();
    }
}
