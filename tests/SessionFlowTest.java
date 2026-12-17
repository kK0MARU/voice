package ru.voiceflow;
public class SessionFlowTest {
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    SessionFlow f=new SessionFlow();
    check(!f.begin()&&!f.end()&&!f.stop()&&!f.dictate("до запуска"));
    check(f.launch()&&!f.launch());
    check(!f.dictate("между задачами"));
    check(f.begin()&&!f.begin());
    check(f.dictate("найди источник"));
    check(f.dictate("и сравни данные"));
    check(f.end()&&!f.end());
    check(!f.dictate("лишние слова"));
    check(f.begin()&&f.end()); // empty tasks are discarded
    check(f.begin()&&f.dictate("построй график"));
    check(f.stop()&&!f.active()&&!f.taskOpen()&&f.count()==2);
    check(f.numberedBody().equals("Задача 1.\nнайди источник и сравни данные\n\nЗадача 2.\nпострой график"));
    check(!f.stop()&&!f.dictate("после стоп"));
    check(f.launch()&&f.count()==0&&f.numberedBody().isEmpty());
    check(f.stop()&&f.numberedBody().isEmpty());
    System.out.println("SessionFlow OK");
  }
}
