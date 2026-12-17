package ru.voiceflow;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.zip.*;

final class ModelFiles {
    static final String URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip";
    static File model(Context c) { return new File(c.getFilesDir(), "vosk-ru"); }
    static boolean ready(Context c) { return valid(model(c)); }
    static boolean valid(File f) {
        return new File(f,"am/final.mdl").length()>0 && new File(f,"conf/model.conf").length()>0 &&
            new File(f,"graph/HCLr.fst").length()>0 && new File(f,"graph/Gr.fst").length()>0;
    }
    static boolean bundled(Context c){try(InputStream in=c.getAssets().open("vosk-ru.zip")){return true;}catch(IOException e){return false;}}
    static synchronized void installBundled(Context c)throws IOException{
        if(ready(c))return;
        try(InputStream raw=c.getAssets().open("vosk-ru.zip")){installStream(c,raw);}
        catch(FileNotFoundException e){throw new IOException("Русская модель не установлена. Импортируйте ZIP на главном экране.",e);}
    }
    static synchronized void install(Context c,Uri uri)throws IOException{
        if(ready(c))return;
        try(InputStream raw=c.getContentResolver().openInputStream(uri)){if(raw==null)throw new IOException("Не удалось открыть ZIP");installStream(c,raw);}
    }
    private static void installStream(Context c,InputStream raw)throws IOException{
        if(ready(c))return;
        File stage = new File(c.getFilesDir(),"model-staging"); erase(stage);
        if (!stage.mkdirs()) throw new IOException("Не удалось создать временную папку");
        try {
            try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw))) {
                ZipEntry e; long total=0; int entries=0; byte[] buf = new byte[32768];
                String prefix = stage.getCanonicalPath()+File.separator;
                while((e=zip.getNextEntry())!=null) {
                    if(++entries>2000) throw new IOException("Слишком много файлов");
                    File dest = new File(stage,e.getName());
                    if(!dest.getCanonicalPath().startsWith(prefix)) throw new IOException("Недопустимый путь в ZIP");
                    if(e.isDirectory()) { if(!dest.isDirectory()&&!dest.mkdirs()) throw new IOException("Ошибка папки"); }
                    else {
                        File parent=dest.getParentFile(); if(!parent.isDirectory()&&!parent.mkdirs()) throw new IOException("Ошибка папки");
                        try(OutputStream out=new FileOutputStream(dest)) { int n; while((n=zip.read(buf))!=-1) {
                            total+=n; if(total>220L*1024*1024) throw new IOException("Модель слишком большая"); out.write(buf,0,n);
                        }}
                    }
                    zip.closeEntry();
                }
            }
            File source=stage;
            if(!valid(source)) {
                File[] children=stage.listFiles(File::isDirectory); source=null;
                if(children!=null) for(File f:children) if(valid(f)) {source=f;break;}
            }
            if(source==null || !valid(source)) throw new IOException("Нужен оригинальный ZIP vosk-model-small-ru-0.22");
            try(org.vosk.Model ignored = new org.vosk.Model(source.getAbsolutePath())) { }
            File target=model(c); erase(target);
            if(!source.renameTo(target)) throw new IOException("Не удалось сохранить модель");
        } finally { erase(stage); }
    }
    private static void erase(File f) { File[] cs=f.listFiles(); if(cs!=null) for(File x:cs) erase(x); if(f.exists()) f.delete(); }
}

