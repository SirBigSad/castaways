package com.castaway.sim;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import com.castaway.sim.engine.Person;
import com.castaway.sim.engine.Sim;

/**
 * Castaway sim ticker — a foreground service that keeps the island running
 * in real time while the app is closed.
 *
 * <p>Wall time becomes sim minutes in real time (v1.8.9 — the
 * v1.8.8 speed layer is gone): one real minute is one sim minute,
 * always. The tick below still runs once per wall minute and calls
 * {@link SimStore#advanceToNow()}, which owes minutes at real time —
 * one tick advances 1 sim-minute, which is still a few milliseconds
 * of engine work, so the interval stays a wall minute.
 *
 * <ul>
 *   <li>On start: loads (or creates) the world via {@link SimStore}, runs
 *       {@link SimStore#advanceToNow()} to catch up any time missed while
 *       the service was dead, then ticks once per real minute.</li>
 *   <li>Each tick (background thread): {@code SimStore.advanceToNow()} —
 *       normally 1 minute, more after a Doze gap
 *       (catch-up is capped at 366 sim-days per call and continues on
 *       the next tick) — then refreshes the persistent notification.
 *       State is persisted every 5 ticks, on destroy, and when the task
 *       is removed.</li>
 *   <li>All Sim access goes through {@link SimStore} under its single lock
 *       ({@code SimStore.LOCK}); the tick never blocks the main thread.</li>
 *   <li>No wake locks beyond the foreground service itself, and no exact
 *       alarms: Doze gaps are covered by catch-up on the next tick/start/
 *       open, so the service does not fight Doze.</li>
 *   <li>If the user denies the POST_NOTIFICATIONS runtime permission the
 *       system simply hides the notification; the service keeps running
 *       and must not crash. Notification updates go through
 *       NotificationManager.notify(), which is a no-op when hidden.</li>
 * </ul>
 */
public class SimService extends Service {
    private static final String TAG = "SimService";
    public static final String CHANNEL_ID = "castaway-sim";
    public static final int NOTIFICATION_ID = 1;

    private static final long TICK_INTERVAL_MS = 60_000L; // one real minute
    private static final int SAVE_EVERY_TICKS = 5;

    private HandlerThread tickThread;
    private Handler tickHandler;
    private boolean ticking;
    private int ticksSinceSave;

    @Override
    public void onCreate() {
        super.onCreate();
        SimStore.init(this);
        createNotificationChannel();
        tickThread = new HandlerThread("castaway-tick");
        tickThread.start();
        tickHandler = new Handler(tickThread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Foreground FIRST, before any sim work: startForegroundService()
        // gives us only seconds before the system kills us, and catch-up
        // after a long gap can take longer than that.
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        Log.i(TAG, "foreground service started");

        if (!ticking) {
            ticking = true;
            ticksSinceSave = 0;
            tickHandler.post(tickRunnable);
        }
        return START_STICKY;
    }

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (!ticking) return;
            try {
                // Catch-up + one tick in one step: normally advances
                // 1 minute; after a Doze gap or a service restart it
                // advances by the whole elapsed wall-clock time at
                // real time, so no time is ever lost (capped at 366
                // sim-days per call).
                SimStore.advanceToNow();
                maybeAutoPause();
                ticksSinceSave++;
                if (ticksSinceSave >= SAVE_EVERY_TICKS) {
                    SimStore.save();
                    ticksSinceSave = 0;
                }
                updateNotification();
                maybeNotifyNews();
            } catch (Exception e) {
                // A tick must never kill the service: log and keep ticking.
                Log.e(TAG, "tick failed, will retry next minute", e);
            }
            if (ticking) {
                tickHandler.postDelayed(this, delayToNextMinuteBoundary());
            }
        }
    };

    /**
     * v1.8.11 auto-pause (doc 5.12): each tick, if "Pause on critical"
     * is ON and the sim is not already paused and any living person is
     * Critical, pause the sim. Critical is the shared status language
     * ({@link CodexWidgets#statusFor}: worst of health / water / food
     * below the Critical threshold — water uses the user's
     * "Water critical below" pref, default 25). Only the auto-pause
     * path ever sets paused (default OFF, no manual pause control
     * exists anywhere — Pedro removed pause in v1.8.9); the Settings
     * sheet offers the resume row while paused.
     */
    private void maybeAutoPause() {
        if (!CodexPrefs.isPauseOnCritical(this) || CodexPrefs.isPaused(this)) {
            return;
        }
        Person critical;
        synchronized (SimStore.LOCK) {
            critical = firstCriticalPerson(this, SimStore.sim());
        }
        if (critical == null) {
            return;
        }
        SimStore.setPaused(true);
        Log.i(TAG, "auto-pause: " + critical.firstName + " is critical");
        updateNotification();
    }

    /**
     * First living person whose shared status is Critical, or null.
     * Package-private so the v1.8.11 pause harness test can call it
     * directly. The caller must hold {@link SimStore#LOCK}.
     */
    static Person firstCriticalPerson(android.content.Context ctx, Sim sim) {
        if (sim == null) {
            return null;
        }
        for (Person p : sim.people) {
            if (CodexWidgets.statusFor(ctx, sim, p)
                    == CodexWidgets.Status.CRITICAL) {
                return p;
            }
        }
        return null;
    }

    /** Delay until the next wall-clock minute boundary, so ticks stay aligned to real minutes. */
    private static long delayToNextMinuteBoundary() {
        long now = System.currentTimeMillis();
        long delay = TICK_INTERVAL_MS - (now % TICK_INTERVAL_MS);
        return delay <= 0 ? TICK_INTERVAL_MS : delay;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // App swiped away: persist now (the process may be killed next).
        Log.i(TAG, "task removed; saving state");
        try {
            SimStore.save();
        } catch (Exception e) {
            Log.e(TAG, "save on task removed failed", e);
        }
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        ticking = false;
        if (tickHandler != null) {
            tickHandler.removeCallbacks(tickRunnable);
        }
        if (tickThread != null) {
            tickThread.quitSafely();
        }
        try {
            SimStore.save();
        } catch (Exception e) {
            Log.e(TAG, "save on destroy failed", e);
        }
        stopForeground(true);
        Log.i(TAG, "foreground service stopped; state saved");
        super.onDestroy();
    }

    @Override
    public android.os.IBinder onBind(Intent intent) {
        return null;
    }

    // ---- notification ----

    private static final String NEWS_CHANNEL = "castaway-news";

    /**
     * v2.0: tells the user when something big happens while the app is
     * closed -- a death, a birth, an arrival or departure, a new place.
     * One notification that lists what is new; tapping it opens the app.
     */
    private void maybeNotifyNews() {
        android.content.SharedPreferences prefs = getSharedPreferences(Extras.PREFS, MODE_PRIVATE);
        java.util.List<String> lines = new java.util.ArrayList<>();
        long newest;
        synchronized (SimStore.LOCK) {
            Sim sim = SimStore.sim();
            if (sim == null) return;
            newest = sim.elapsedMinutes;
            long last = prefs.getLong("news-last", -1);
            if (last < 0 || last > newest) { prefs.edit().putLong("news-last", newest).apply(); return; }
            if (newest == last) return;
            java.util.Set<Long> found = new java.util.HashSet<>();
            for (long m : sim.island.discoveredMinute) if (m > 0) found.add(m);
            for (com.castaway.sim.engine.EventLog.Entry e : sim.log.since(last + 1)) {
                String cat = e.category;
                boolean big = com.castaway.sim.engine.EventLog.DEATH.equals(cat)
                        || com.castaway.sim.engine.EventLog.BIRTH.equals(cat)
                        || com.castaway.sim.engine.EventLog.DEPARTURE.equals(cat)
                        || (com.castaway.sim.engine.EventLog.DISCOVERY.equals(cat) && found.contains(e.minute));
                if (big && lines.size() < 6) lines.add(Facts.split(e.text)[0]);
            }
        }
        prefs.edit().putLong("news-last", newest).apply();
        if (lines.isEmpty() || MainActivity.inFront || !Extras.newsOn(this)) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(new NotificationChannel(NEWS_CHANNEL, "Island news",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        android.content.Intent open = new android.content.Intent(this, MainActivity.class);
        android.app.PendingIntent tap = android.app.PendingIntent.getActivity(this, 1, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        Notification.InboxStyle style = new Notification.InboxStyle();
        for (String l : lines) style.addLine(l);
        Notification n = new Notification.Builder(this, NEWS_CHANNEL)
                .setContentTitle(lines.size() == 1 ? "News from the island" : lines.size() + " things happened on the island")
                .setContentText(lines.get(0))
                .setStyle(style)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build();
        manager.notify(7301, n);
    }

    private void updateNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    /**
     * Notification text is a short locked read of the world: island day and
     * time, how many are alive, and fire status. Kept short on purpose —
     * the lock is held only for the read, not for building the notification.
     *
     * <p>v1.8.11: while paused the notification says so, with the day and
     * 12-hour time and the critical person's first name, so the sentence
     * is unique per the uniqueness rule: "Paused Day 14, 6:20 PM — Maya
     * is critical." The name is re-read from the (frozen) sim on every
     * build, so a rebuild after a restart still names the right person.
     */
    private Notification buildNotification() {
        if (SimStore.catchingUp) {
            // v2.0: never wait on the sim while it is catching up.
            return new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("Castaway")
                    .setContentText("Catching up on the days you missed.")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setOngoing(true)
                    .build();
        }
        int day;
        int hour;
        int minute;
        int alive;
        boolean fireLit;
        boolean paused;
        String criticalName = null;
        synchronized (SimStore.LOCK) {
            Sim sim = SimStore.sim();
            day = sim.dayNumber() + 1;
            hour = sim.hourOfDay();
            minute = sim.minuteOfDay() % 60;
            alive = sim.aliveCount();
            fireLit = sim.island.fireLit;
            Person critical = firstCriticalPerson(this, sim);
            criticalName = critical == null ? null : critical.firstName;
        }
        paused = CodexPrefs.isPaused(this);
        if (paused) {
            String text = "Paused Day " + day + ", " + WikiUi.clock12(hour, minute)
                    + (criticalName == null ? "" : " — " + criticalName + " is critical.");
            Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                    .setContentTitle("Castaway — Paused")
                    .setContentText(text)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setOngoing(true);
            return builder.build();
        }
        String title = "Castaway — Day " + day + ", "
                + WikiUi.clock12(hour, minute);
        String text = alive + " alive · Fire "
                + (fireLit ? "lit" : "out — needs remaking");
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setOngoing(true);
        return builder.build();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.notification_channel_description));
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }
}
