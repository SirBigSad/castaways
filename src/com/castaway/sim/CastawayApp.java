package com.castaway.sim;

import android.app.Application;

/**
 * PLACEHOLDER — Castaway application class.
 * Empty for now. The sim engine / UI agents will add state init here
 * (state load, catch-up trigger) when they land.
 */
public class CastawayApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Give SimStore its application context so the UI can read the world
        // (SimStore.sim()) and run catch-up (SimStore.advanceToNow()) even
        // when the foreground service is not running.
        SimStore.init(this);
    }
}
