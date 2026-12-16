import ru.voiceflow.*;
public class SessionRulesTest {
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    String[] p=SessionRules.DEFAULTS.clone();
    check(SessionRules.validPhrases(p));
    check(SessionRules.parse("Начать сессию для ДАНО",p).arg.equals("дано"));
    check(SessionRules.parse("начать подраздел Интерфейс",p).key.equals("subsection"));
    check(SessionRules.parse("завершить и отправить",p).key.equals("send"));
    check(SessionRules.parse("затем нужно завершить и отправить файл",p)==null);
    check(SessionRules.parse("завершить и отправить [unk]",p)==null);
    check(SessionRules.chatUrl("https://chatgpt.com/c/abc-12345?x=3").equals("https://chatgpt.com/c/abc-12345"));
    check(SessionRules.chatUrl("chatgpt.com/g/my-gpt/c/abc-12345")!=null);
    check(SessionRules.chatUrl("https://chatgpt.com/share/abc-12345")==null);
    check(SessionRules.chatUrl("https://chatgpt.com.evil.example/c/abc-12345")==null);
    check(SessionRules.chatUrl("https://evil@chatgpt.com/c/abc-12345")==null);
    check(SessionRules.chatUrl("https://chatgpt.com:443/c/abc-12345")==null);
    check(SessionRules.heading(2,"тест").equals("\n\n### тест\n\n"));
    p[10]=p[0]+" сейчас";check(!SessionRules.validPhrases(p));
    System.out.println("SessionRules OK");
  }
}
