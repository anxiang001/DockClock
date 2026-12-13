package app.dockclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Insets;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.util.function.Consumer;

final class ClockSurface extends FrameLayout implements SensorEventListener {
    private final ClockView clock;
    private final ClockPreferences preferences;
    private final Window window;
    private final SensorManager sensors;
    private final Consumer<PowerState> onPower;
    private final BroadcastReceiver batteryChanges = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updatePower(PowerState.from(intent));
        }
    };
    private boolean observing;
    private boolean night;

    ClockSurface(Context context, Window window, Consumer<PowerState> onPower) {
        super(context);
        this.window = window;
        this.onPower = onPower;
        preferences = new ClockPreferences(context);
        sensors = context.getSystemService(SensorManager.class);
        clock = new ClockView(context, false);
        setBackgroundColor(Color.BLACK);
        addView(clock, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets cutout = insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
                setPadding(cutout.left, cutout.top, cutout.right, cutout.bottom);
            } else if (Build.VERSION.SDK_INT >= 28) {
                DisplayCutout cutout = insets.getDisplayCutout();
                if (cutout == null) setPadding(0, 0, 0, 0);
                else setPadding(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                        cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
            }
            return insets;
        });
    }

    void start() {
        if (observing) return;
        observing = true;
        ClockPreferences.Face face = preferences.face();
        clock.setAppearance(face, preferences.palette(face), preferences.city(face));
        setBackgroundColor(clock.backdrop());
        PowerState.register(getContext(), batteryChanges, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        Sensor light = sensors.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (preferences.night() && light != null) {
            sensors.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL);
        }
        updatePower(PowerState.current(getContext()));
    }

    void stop() {
        if (!observing) return;
        observing = false;
        getContext().unregisterReceiver(batteryChanges);
        sensors.unregisterListener(this);
        setNight(false);
    }

    void setExit(Runnable exit) {
        clock.setOnClickListener(view -> exit.run());
        if (Build.VERSION.SDK_INT >= 30) {
            clock.setStateDescription(getContext().getString(R.string.close_clock));
        }
    }

    private void updatePower(PowerState power) {
        clock.setPower(power);
        onPower.accept(power);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!observing) return;
        float lux = event.values[0];
        // Two thresholds keep the palette stable around the boundary.
        if (lux >= 0) setNight(night ? lux < 14 : lux <= 7);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void setNight(boolean enabled) {
        if (night == enabled) return;
        night = enabled;
        clock.setNight(night);
        setBackgroundColor(clock.backdrop());
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.screenBrightness = night ? 0.065f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        window.setAttributes(attributes);
    }
}
