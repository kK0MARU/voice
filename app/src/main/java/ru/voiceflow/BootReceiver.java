package ru.voiceflow;
import android.content.*;

public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && new Store(c).wanted() && ModelFiles.ready(c))
            Notifications.event(c,Notifications.BOOT_ID,"VoiceFlow · готов к запуску","Нажмите, чтобы возобновить прослушивание. Все команды сохранены.",android.app.PendingIntent.getActivity(c,4,new Intent(c,ResumeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP),android.app.PendingIntent.FLAG_IMMUTABLE|android.app.PendingIntent.FLAG_UPDATE_CURRENT));
    }
}
