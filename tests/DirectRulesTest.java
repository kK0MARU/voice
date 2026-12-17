package ru.voiceflow;
import java.util.*;
import static ru.voiceflow.DirectRules.Phase.*;
public final class DirectRulesTest {
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args){
    check("launch".equals(DirectRules.command("Запуск!",.9)));
    check("begin".equals(DirectRules.command("начало задачи",.9)));
    check("end".equals(DirectRules.command("конец",.9)));
    check("stop".equals(DirectRules.command("стоп",.9)));
    check(DirectRules.command("стоп",.6)==null);
    check(DirectRules.command("произнеси стоп",.99)==null);
    check(DirectRules.command("[unk] стоп",.99)==null);
    check(DirectRules.clean("Найди данные. Конец.","конец").equals("Найди данные."));
    check(DirectRules.clean("Начало и конец главы.","конец").equals("Начало и конец главы."));
    check(DirectRules.clean("Стоп.","стоп").isEmpty());
    check(DirectRules.clean("Конец","").equals("Конец"));
    check(DirectRules.numbered(Arrays.asList("Первая","","Вторая")).equals("Задача 1.\nПервая\n\nЗадача 2.\nВторая"));
    check(DirectRules.exact("a\n\nb","a b"));
    check(DirectRules.can(IDLE,"launch")&&!DirectRules.can(IDLE,"stop"));
    check(DirectRules.can(READY,"begin")&&DirectRules.can(READY,"stop"));
    check(DirectRules.can(RECORDING,"end")&&DirectRules.can(RECORDING,"stop"));
    check(!DirectRules.can(ENDING,"stop")&&!DirectRules.can(SENDING,"stop"));
    System.out.println("DirectRules OK");
  }
}
