import ru.voiceflow.Command;
import java.util.*;
public class CommandTest {
    static int checks;
    static void check(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        Command a=new Command("a","Свет","torch_on",Arrays.asList("ниче не видно","ничего не видно","включи свет"),true);
        Command b=new Command("b","Тише","volume_down",Arrays.asList("потише"),false);
        List<Command> cs=Arrays.asList(a,b);
        check(Command.normalize("  ЁЛКА,   СВЕТ! ").equals("елка свет"),"normalization");
        check(Command.parsePhrases("свет\nСВЕТ!; тише\n  \n").equals(Arrays.asList("свет","тише")),"deduplication");
        check(Command.match(cs,"НИЧЕ НЕ ВИДНО!")==a,"example");
        check(Command.match(cs,"ничего не видно")==a,"alias");
        check(Command.match(cs,"пожалуйста включи свет")==null,"no substring match");
        check(Command.match(cs,"потише")==null,"disabled");
        check(Command.match(cs,"[unk] включи свет")==null,"unknown token");
        check(Command.match(cs,"")==null,"empty");
        check(Command.match(cs,null)==null,"null");
        check(Command.duplicate(cs,"",Arrays.asList("ПОТИШЕ!"))!=null,"duplicates including disabled");
        check(Command.duplicate(cs,"a",a.phrases)==null,"edit own phrases");
        Command.Cooldown d=new Command.Cooldown();
        check(d.allow("a",0),"first command");check(!d.allow("a",1799),"cooldown");check(d.allow("a",1800),"cooldown end");check(d.allow("b",1810),"different command");
        check(Command.match(cs,"не включи свет")==null,"negation");
        System.out.println("PASS: "+checks+" command logic checks");
    }
}
