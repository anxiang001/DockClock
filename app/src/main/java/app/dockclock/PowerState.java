package app.dockclock;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;

record PowerState(int source, int percent) {
    static PowerState from(Intent intent) {
        if (intent == null) return new PowerState(0, -1);
        int plugged = Math.max(0, intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0));
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int percent = level < 0 || scale <= 0 ? -1 : Math.min(100, Math.round(level * 100f / scale));
        return new PowerState(plugged, percent);
    }

    static PowerState current(Context context) {
        return from(context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
    }

    // Callers register only protected system broadcasts, including on Android 12 and earlier.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    static void register(Context context, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    boolean connected() {
        return source > 0;
    }

    boolean wireless() {
        return (source & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0;
    }
}
