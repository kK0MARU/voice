package ru.voiceflow;
public class SessionRulesTest {
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    String[] p=SessionRules.DEFAULTS.clone();
    check(SessionRules.validPhrases(p));
    check(SessionRules.parse("Запуск!",p).equals("launch"));
    check(SessionRules.parse("НАЧАЛО",p).equals("begin"));
    check(SessionRules.parse("конец задачи",p).equals("end"));
    check(SessionRules.parse("стоп",p).equals("stop"));
    check(SessionRules.parse("затем нажми стоп",p)==null);
    check(SessionRules.parse("стоп [unk]",p)==null);
    check(SessionRules.acceptCommand("launch",.40));
    check(!SessionRules.acceptCommand("stop",.40));
    check(SessionRules.acceptCommand("stop",.50));
    check(SessionRules.chatUrl("https://chatgpt.com/c/abc-12345?x=3").equals("https://chatgpt.com/c/abc-12345"));
    check(SessionRules.chatUrl("chatgpt.com/g/my-gpt/c/abc-12345")!=null);
    check(SessionRules.chatUrl("https://chatgpt.com/share/abc-12345")==null);
    check(SessionRules.chatUrl("https://chatgpt.com.evil.example/c/abc-12345")==null);
    check(SessionRules.chatUrl("https://evil@chatgpt.com/c/abc-12345")==null);
    check(SessionRules.chatUrl("https://chatgpt.com:443/c/abc-12345")==null);
    check(SessionRules.canonicalText("one\n\n two\u00a0three").equals("one two three"));
    p[3]="запуск";check(!SessionRules.validPhrases(p));
    p[3]="конец задачи";check(!SessionRules.validPhrases(p));
    System.out.println("SessionRules OK");
  }
}
