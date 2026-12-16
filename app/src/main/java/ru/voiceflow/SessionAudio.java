package ru.voiceflow;

import java.io.*;

/** Single audio stream: 16 kHz, mono, signed PCM WAV, with crash recovery. */
final class SessionAudio implements Closeable {
    private static final long MAX=230400000L; // two hours
    private final RandomAccessFile f;
    private final byte[] scratch=new byte[3200];
    private long size,lastSync;
    SessionAudio(File path)throws IOException {f=new RandomAccessFile(path,"rw");f.setLength(0);header(f,0);f.seek(44);}
    void append(short[] a,int n)throws IOException{if(size+n*2L>MAX)throw new IOException("Достигнут лимит аудио (2 часа)");int off=0;while(off<n){int k=Math.min(n-off,scratch.length/2);for(int i=0;i<k;i++){short s=a[off+i];scratch[2*i]=(byte)s;scratch[2*i+1]=(byte)(s>>>8);}f.write(scratch,0,2*k);size+=2L*k;off+=k;}if(size-lastSync>=32000){header(f,size);f.seek(44+size);lastSync=size;}}
    @Override public void close()throws IOException{try{header(f,size);f.getFD().sync();}finally{f.close();}}
    static void repair(File path)throws IOException{if(!path.exists())return;try(RandomAccessFile r=new RandomAccessFile(path,"rw")){long n=Math.max(0,(r.length()-44)&~1L);r.setLength(44+n);header(r,n);}}
    private static void i(RandomAccessFile f,long x,int bytes)throws IOException{for(int j=0;j<bytes;j++)f.write((int)(x>>>(j*8))&255);}
    private static void header(RandomAccessFile f,long n)throws IOException{f.seek(0);f.writeBytes("RIFF");i(f,n+36,4);f.writeBytes("WAVEfmt ");i(f,16,4);i(f,1,2);i(f,1,2);i(f,16000,4);i(f,32000,4);i(f,2,2);i(f,16,2);f.writeBytes("data");i(f,n,4);}
}
