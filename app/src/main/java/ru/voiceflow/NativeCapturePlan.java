package ru.voiceflow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure state machine. Sample offsets refer to 16 kHz PCM in the original WAV. */
final class NativeCapturePlan {
    static final long MAX_SAMPLES=16000L*350;
    boolean active,open;
    long samples,start;
    final List<long[]> tasks=new ArrayList<>();
    boolean apply(String key){
        switch(key){
            case "launch":
                if(active)return false;
                active=true;open=false;samples=0;start=0;tasks.clear();return true;
            case "begin":
                if(!active||open)return false;
                open=true;start=samples;return true;
            case "end":
                if(!active||!open)return false;
                closeTask();return true;
            case "stop":
                if(!active)return false;
                if(open)closeTask();
                active=false;return true;
            default:return false;
        }
    }
    void closeTask(){if(samples>start)tasks.add(new long[]{start,samples});open=false;}
    String marks(){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<tasks.size();i++){
            long[] t=tasks.get(i);
            out.append(i+1).append(": ").append(time(t[0])).append(" — ").append(time(t[1])).append("\n");
        }
        if(open)out.append("Незавершённая задача: ").append(time(start)).append("\n");
        return out.toString();
    }
    static String time(long samples){
        long sec=samples/16000L;
        return String.format(Locale.ROOT,"%02d:%02d.%01d",sec/60,sec%60,(samples%16000)/1600);
    }
    static String prompt(String id,String marks){
        return "Обработай приложенную оригинальную аудиозапись на русском языке. "+
            "Команды «запуск», «начало», «конец», «стоп» служебные: не включай их в задания. "+
            "Выдели отдельные задачи между «начало» и «конец», сохрани точные формулировки, числа, имена и ограничения. "+
            "Если команда «конец» пропущена перед «стоп», заверши текущую задачу. "+
            "Если локальная метка неточна или отсутствует, ориентируйся на слышимые команды. "+
            "Не считай речь между задачами поручением. Если поручений нет, сообщи об этом. "+
            "Сначала структурируй задачи, затем сразу выполни все допустимые задачи в этом чате, используя доступные инструменты при необходимости; "+
            "не выдумывай неразборчивые детали.\n\nЛокальные метки времени (приблизительные):\n"+
            (marks.trim().isEmpty()?"нет, ориентируйся на аудио":marks.trim())+
            "\n\nID записи: "+id;
    }
}
