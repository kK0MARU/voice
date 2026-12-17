package ru.voiceflow;
import java.io.*;
public class SessionAudioTest {
  static void check(boolean b){if(!b)throw new AssertionError();}
  static int le(RandomAccessFile r)throws Exception{return r.readUnsignedByte()|r.readUnsignedByte()<<8|r.readUnsignedByte()<<16|r.readUnsignedByte()<<24;}
  public static void main(String[] args)throws Exception{
    File f=File.createTempFile("voiceflow-test",".wav");
    try{
      try(SessionAudio a=new SessionAudio(f)){a.append(new short[]{0,1,-1,32767,-32768},5);}
      try(RandomAccessFile r=new RandomAccessFile(f,"rw")){check(r.length()==54);r.seek(4);check(le(r)==46);r.seek(40);check(le(r)==10);r.seek(54);r.write(1);r.write(2);r.write(3);}
      SessionAudio.repair(f);
      try(RandomAccessFile r=new RandomAccessFile(f,"r")){check(r.length()==56);r.seek(40);check(le(r)==12);}
    }finally{f.delete();}
    System.out.println("SessionAudio OK");
  }
}
