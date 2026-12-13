package app.dockclock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;

import java.io.IOException;

public final class UpdateJobService extends JobService {
    private static final String CHANNEL = "app_updates";
    static final int NOTIFICATION_ID = 8;
    static final String OPEN_UPDATES = "app.dockclock.OPEN_UPDATES";

    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;

    @Override
    public boolean onStartJob(JobParameters params) {
        String source = UpdateFeed.source(this);
        if (source.isEmpty()) return false;
        worker = new Thread(() -> load(params, source), "dockclock-update-job");
        worker.start();
        return true;
    }

    private void load(JobParameters params, String source) {
        Thread current = Thread.currentThread();
        try {
            UpdateFeed.Release release = UpdateFeed.load(source);
            main.post(() -> {
                if (worker != current) return;
                worker = null;
                if (source.equals(UpdateFeed.source(this))) notifyIfNew(release);
                jobFinished(params, false);
            });
        } catch (IOException | JSONException | IllegalArgumentException e) {
            main.post(() -> {
                if (worker != current) return;
                worker = null;
                jobFinished(params, false);
            });
        }
    }

    private void notifyIfNew(UpdateFeed.Release release) {
        if (!UpdateFeed.isNew(this, release) || release.code() <= UpdateFeed.notified(this)) return;
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "版本更新", NotificationManager.IMPORTANCE_DEFAULT));
        if (!notifications.areNotificationsEnabled()
                || notifications.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) {
            return;
        }
        Intent open = new Intent(this, MainActivity.class).setAction(OPEN_UPDATES)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent action = PendingIntent.getActivity(this, NOTIFICATION_ID, open, PendingIntent.FLAG_IMMUTABLE);
        notifications.notify(NOTIFICATION_ID, new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle("靠岸时钟有新版本")
                .setContentText("版本 " + release.version() + "  ·  查看更新")
                .setContentIntent(action)
                .setAutoCancel(true)
                .build());
        UpdateFeed.markNotified(this, release.code());
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (worker != null) worker.interrupt();
        worker = null;
        return false;
    }
}
