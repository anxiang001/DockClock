package app.dockclock;

import android.os.SystemClock;

import java.time.ZonedDateTime;

record BedsideState(ZonedDateTime time, String hour, String minute, String dayPeriod, String date,
                    String weekday, PowerState power, boolean night, boolean use24Hour,
                    ClockPreferences.City city, boolean smoothSweep, long sampledAtNanos) {
    double sweepSeconds() {
        if (!smoothSweep || sampledAtNanos == 0) return time.getSecond();
        double elapsed = (SystemClock.elapsedRealtimeNanos() - sampledAtNanos) / 1_000_000_000d;
        return time.getSecond() + time.getNano() / 1_000_000_000d + elapsed;
    }
}
