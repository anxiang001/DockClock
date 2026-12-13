package app.dockclock;

import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

final class UpdateFeed {
    static final int JOB_ID = 36;
    private static final int MAX_BYTES = 64 * 1024;

    record Release(long code, String version, String notes, String page) {}

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("update_feed", Context.MODE_PRIVATE);
    }

    static String source(Context context) {
        return store(context).getString("source", context.getString(R.string.default_update_feed));
    }

    static void saveSource(Context context, String source) {
        if (source.equals(source(context))) return;
        store(context).edit().putString("source", source).remove("notified").apply();
        context.getSystemService(NotificationManager.class).cancel(UpdateJobService.NOTIFICATION_ID);
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        jobs.cancel(JOB_ID);
        schedule(context);
    }

    static void schedule(Context context) {
        if (source(context).isEmpty()) return;
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(JOB_ID) != null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, UpdateJobService.class))
                .setPeriodic(TimeUnit.DAYS.toMillis(1))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build();
        jobs.schedule(job);
    }

    static long notified(Context context) {
        return store(context).getLong("notified", 0L);
    }

    static void markNotified(Context context, long code) {
        store(context).edit().putLong("notified", code).apply();
    }

    static String https(String value) {
        URI uri = URI.create(value.trim());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("An HTTPS URL with a host is required.");
        }
        return uri.toASCIIString();
    }

    static Release load(String source) throws IOException, JSONException {
        URL url = URI.create(https(source)).toURL();
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
        conn.setRequestProperty("Accept", "application/json");
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setInstanceFollowRedirects(false);
        try {
            if (conn.getResponseCode() != HttpsURLConnection.HTTP_OK) {
                throw new IOException("Update feed did not return HTTP 200.");
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int count;
                while ((count = in.read(chunk)) != -1) {
                    if (buffer.size() + count > MAX_BYTES) throw new IOException("Update feed is too large.");
                    buffer.write(chunk, 0, count);
                }
                return parse(new JSONObject(buffer.toString(StandardCharsets.UTF_8.name())));
            }
        } finally {
            conn.disconnect();
        }
    }

    private static Release parse(JSONObject json) throws JSONException {
        long code = json.getLong("versionCode");
        String version = json.getString("versionName").trim();
        String notes = json.optString("notes", "");
        if (code < 1 || code > Integer.MAX_VALUE || version.isEmpty() || version.length() > 40) {
            throw new JSONException("Invalid update version.");
        }
        if (notes.length() > 2500) notes = notes.substring(0, 2500);
        return new Release(code, version, notes, https(json.getString("releaseUrl")));
    }

    static PackageInfo installed(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("deprecation")
    static boolean isNew(Context context, Release release) {
        PackageInfo info = installed(context);
        long current = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
        return release.code() > current;
    }
}
