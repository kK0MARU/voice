import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.io.*;
import java.util.*;
public class ParseJava {
    public static void main(String[] args)throws Exception{
        JavaCompiler c=ToolProvider.getSystemJavaCompiler();DiagnosticCollector<JavaFileObject> dc=new DiagnosticCollector<>();
        try(StandardJavaFileManager fm=c.getStandardFileManager(dc,null,java.nio.charset.StandardCharsets.UTF_8)){
            JavacTask task=(JavacTask)c.getTask(null,fm,dc,List.of("-proc:none"),null,fm.getJavaFileObjectsFromStrings(Arrays.asList(args)));
            int n=0;for(var unit:task.parse())n++;
            for(var d:dc.getDiagnostics())if(d.getKind()==Diagnostic.Kind.ERROR)throw new AssertionError(d);
            System.out.println("PASS: Java syntax parsed for "+n+" files (not Android API type checking)");
        }
    }
}
