package org.qtproject.qt.android;

import android.app.Activity;

/**
 * Shim exposing QtNative.setActivity (package-private) to the native
 * shell Activities.
 *
 * Qt captures the Android context once, at library-load time. The shell
 * loads the engine library from EngineBridge's static initializer, which
 * can run before any QtActivity exists (the home screen); without a
 * context already registered here, that capture is null and the later
 * Qt bootstrap dies in QtApkFileEngine with
 * "no Qt platform plugin could be initialized".
 *
 * Each Activity therefore calls set(this) as the first statement of
 * onCreate, before anything can trigger the engine-library load.
 */
public final class QtAndroidContext {
    private QtAndroidContext() {
    }

    private static Activity s_activity;

    public static void set(Activity activity) {
        s_activity = activity;
        QtNative.setActivity(activity);
    }

    /** The most recently registered Activity, or null before the first one. */
    public static Activity activity() {
        return s_activity;
    }
}
