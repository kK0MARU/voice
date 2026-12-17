package ru.voiceflow;
import android.app.*;
import android.content.*;

final class Notifications {
    static final int SERVICE_ID=10, BOOT_ID=11, ACTION_ID=12, ERROR_ID=13;
    static void channels(Context c) {
        NotificationManager n=c.getSystemService(NotificationManager.class);
        n.createNotificationChannel(new NotificationChannel("listen","Прослушивание",NotificationManager.IMPORTANCE_LOW));
        n.createNotificationChannel(new NotificationChannel("events","Действия и запуск",NotificationManager.IMPORTANCE_DEFAULT));
    }
    static PendingIntent main(Context c) {
        return PendingIntent.getActivity(c,1,new Intent(c,SessionActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static Notification ongoing(Context c,String message) {
        channels(c);
        PendingIntent stop=PendingIntent.getService(c,2,new Intent(c,VoiceService.class).setAction(VoiceService.STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(c,"listen").setSmallIcon(R.drawable.ic_voice).setContentTitle("VoiceFlow · микрофон").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(main(c)).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).addAction(new Notification.Action.Builder(null,"Остановить",stop).build()).build();
    }
    static void event(Context c,int id,String title,String message,PendingIntent target) {
        channels(c); NotificationManager n=c.getSystemService(NotificationManager.class);
        if(!n.areNotificationsEnabled()) return;
        n.notify(id,new Notification.Builder(c,"events").setSmallIcon(R.drawable.ic_voice).setContentTitle(title).setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(target).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build());
    }
    static void openAction(Context c,Intent i,String name) {
        if(!c.getSystemService(NotificationManager.class).areNotificationsEnabled()) throw new IllegalStateException("Разрешите уведомления");
        PendingIntent p=PendingIntent.getActivity(c,3,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_CANCEL_CURRENT);
        event(c,ACTION_ID,name,"Нажмите, чтобы открыть",p);
    }
}

