package ru.voiceflow;
public final class VoiceFlowApp extends android.app.Application {
    @Override public void onCreate(){super.onCreate();new SessionStore(this).recover();}
}
