package ru.voiceflow;
import android.os.Bundle;
public final class ResumeActivity extends MainActivity {
    private boolean attempted;
    @Override public void onCreate(Bundle b){super.onCreate(b);attempted=b!=null&&b.getBoolean("attempted");}
    @Override protected void onPostResume(){super.onPostResume();if(!attempted){attempted=true;if(VoiceService.current==null)toggle();}}
    @Override protected void onSaveInstanceState(Bundle b){b.putBoolean("attempted",attempted);super.onSaveInstanceState(b);}
}
