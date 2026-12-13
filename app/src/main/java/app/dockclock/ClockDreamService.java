package app.dockclock;

import android.service.dreams.DreamService;

public final class ClockDreamService extends DreamService {
    private ClockSurface surface;
    private boolean wasConnected;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setFullscreen(true);
        setInteractive(false);
        setScreenBright(false);
        surface = new ClockSurface(this, getWindow(), power -> {
            if (power.connected()) wasConnected = true;
            else if (wasConnected) finish();
        });
        setContentView(surface);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        wasConnected = false;
        if (surface != null) surface.start();
    }

    @Override
    public void onDreamingStopped() {
        if (surface != null) surface.stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (surface != null) surface.stop();
        surface = null;
        super.onDetachedFromWindow();
    }
}
