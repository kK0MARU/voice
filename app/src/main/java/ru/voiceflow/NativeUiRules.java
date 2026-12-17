package ru.voiceflow;

import java.util.Locale;
import java.util.regex.Pattern;

/** Pure matching/gesture policy, independent of screen pixel density. */
final class NativeUiRules {
    static String label(CharSequence t){
        if(t==null)return "";
        return t.toString().trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
    }
    static boolean exact(CharSequence candidate,String expected){return label(candidate).equals(label(expected));}
    static boolean control(CharSequence candidate,String expected){
        String s=label(candidate),a=label(expected);
        if(s.equals(a))return true;
        return s.equals(a+", button")||s.equals(a+", кнопка")||s.equals(a+" button")||s.equals(a+" (button)")||s.equals(a+" (кнопка)");
    }
    static boolean id(CharSequence resource,String expected){
        String s=label(resource);int i=s.lastIndexOf('/');if(i>=0)s=s.substring(i+1);
        s=s.replaceAll("[_-]+"," ").trim();
        String a=label(expected).replaceAll("[_-]+"," ");
        return !a.isEmpty()&&(s.equals(a)||s.equals(a+" button")||s.equals("button "+a)||s.equals(a+" icon")||s.equals("icon "+a));
    }
    static boolean file(CharSequence candidate,String filename){
        String c=label(candidate),name=label(filename);
        return !name.isEmpty()&&Pattern.compile("(?<![a-z0-9._-])"+Pattern.quote(name)+"(?![a-z0-9._-])").matcher(c).find();
    }
    static boolean attachment(CharSequence candidate,String filename){
        if(file(candidate,filename))return true;
        String s=label(filename);int dot=s.lastIndexOf('.');
        if(dot<0)return false;
        String stem=s.substring(0,dot);
        return stem.length()>=10 && Pattern.compile("(?<![a-z0-9._-])"+Pattern.quote(stem)+"(?:\\.\\.\\.|…)(?![a-z0-9._-])").matcher(label(candidate)).find();
    }
    static int[] swipeOrder(int remembered){return remembered==1?new int[]{1,-1}:new int[]{-1,1};}
    static boolean sendAllowed(boolean exactText,boolean verifiedFile,boolean selectedChat,boolean priorSend){
        return exactText&&verifiedFile&&selectedChat&&!priorSend;
    }
}
