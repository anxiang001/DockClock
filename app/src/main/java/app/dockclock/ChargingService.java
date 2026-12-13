package app.dockclock;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;

public final class ChargingService extends Service {
    private static final String CHANNEL = "wireless_standby";
    private static final int NOTIFICATION_ID = 7;
    private static final String STOP = "app.dockclock.STOP_MONITOR";
    private static boolean running;

    private ClockPreferences preferences;
    private NotificationManager notifications;
    private PowerState power = new PowerState(0, -1);
    private boolean shownThisSession;
    private boolean registered;

    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                boolean wasWireless = power.wireless();
                power = PowerState.from(intent);
                if (power.wireless() != wasWireless) {
                    if (!power.wireless()) shownThisSession = false;
                    notifications.notify(NOTIFICATION_ID, notification());
                }
            }
            considerOpening(Intent.ACTION_SCREEN_OFF.equals(intent.getAction()));
        }
    };

    static boolean isRunning() {
        return running;
    }

    static boolean start(Context context) {
        if (!Settings.canDrawOverlays(context)) return false;
        try {
            context.startForegroundService(new Intent(context, ChargingService.class));
            return true;
        } catch (IllegalStateException | SecurityException e) {
            return false;
        }
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, ChargingService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        preferences = new ClockPreferences(this);
        notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) preferences.setInstant(false);
        if (!preferences.instant() || !Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (registered) return START_STICKY;

        power = PowerState.current(this);
        // A sticky process restart must not wake the screen a second time for the same charge.
        shownThisSession = intent == null && power.wireless();
        Notification notice = notification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notice);
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        PowerState.register(this, changes, filter);
        registered = true;
        running = true;
        return START_STICKY;
    }

    private void considerOpening(boolean screenJustTurnedOff) {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        if (!preferences.instant() || !power.wireless() || shownThisSession) return;
        PowerManager display = getSystemService(PowerManager.class);
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        if (!screenJustTurnedOff && display.isInteractive() && !keyguard.isKeyguardLocked()) return;
        try {
            startActivity(ClockActivity.intent(this, true));
            shownThisSession = true;
        } catch (ActivityNotFoundException | SecurityException ignored) {
            // The system screen saver remains available if the ROM blocks the wake-up activity.
        }
    }

    private Notification notification() {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent stop = new Intent(this, ChargingService.class).setAction(STOP);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(getString(power.wireless() ? R.string.monitor_active : R.string.monitor_title))
                .setContentText(getString(R.string.monitor_detail))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, flags))
                .addAction(new Notification.Action.Builder(null, getString(R.string.monitor_stop),
                        PendingIntent.getService(this, 1, stop, flags)).build());
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return builder.build();
    }

    @Override
    public void onDestroy() {
        if (registered) unregisterReceiver(changes);
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
