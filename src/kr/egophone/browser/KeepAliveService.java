package kr.egophone.browser;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

public class KeepAliveService extends Service {
    PowerManager.WakeLock wl;
    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            String ch = "ego";
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm.getNotificationChannel(ch) == null)
                nm.createNotificationChannel(new NotificationChannel(ch, "폰 브라우저", NotificationManager.IMPORTANCE_DEFAULT));
            Intent i = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(this, ch)
                .setContentTitle("폰 브라우저 실행 중")
                .setContentText("AI 또는 내가 이 브라우저를 쓰고 있어요")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
            startForeground(1, n);
        }
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "egophone:keep");
        wl.setReferenceCounted(false);
        wl.acquire();
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) { return START_STICKY; }
    @Override public void onDestroy() { if (wl != null && wl.isHeld()) wl.release(); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
