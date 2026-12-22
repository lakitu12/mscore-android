package me.lakitu.musescore;

/**
 * Small Java facade between the native Android front end and the MuseScore
 * engine running in the same process. The native methods are implemented in
 * src/appshell/qml/MuseScore/AppShell/platform/android/androidcommandbar.cpp.
 *
 * Callbacks fire on the Qt thread, callers must marshal to the main thread.
 */
public final class EngineBridge {
    private EngineBridge() {
    }

    public interface Listener {
        void onTitleChanged(String title);

        void onNoteInputChanged(boolean active);

        void onScoreSaved(String path);

        void onBackgroundScoreSaved(String path);

        void onPanelOpened(boolean opened);

        void onNativeDialogRequested(String kind, String pageCode, String subPageCode, int ctxId);
    }

    private static volatile Listener sListener;

    public static void setListener(Listener listener) {
        sListener = listener;
    }

    public static void clearListener(Listener listener) {
        if (sListener == listener) {
            sListener = null;
        }
    }

    /** Called from C++ when the score title changes. */
    public static void onTitleChanged(String title) {
        Listener listener = sListener;
        if (listener != null) {
            listener.onTitleChanged(title);
        }
    }

    /** Called from C++ when note input starts or stops. */
    public static void onNoteInputChanged(boolean active) {
        Listener listener = sListener;
        if (listener != null) {
            listener.onNoteInputChanged(active);
        }
    }

    /** Called from C++ after the current score was saved by the user. */
    public static void onScoreSaved(String path) {
        Listener listener = sListener;
        if (listener != null) {
            listener.onScoreSaved(path);
        }
    }

    /** Called from C++ when the panel sheet opens or closes. */
    public static void onPanelOpened(boolean opened) {
        Listener listener = sListener;
        if (listener != null) {
            listener.onPanelOpened(opened);
        }
    }

    /** Called from C++ after the engine saved a score before switching away. */
    public static void onBackgroundScoreSaved(String path) {
        Listener listener = sListener;
        if (listener != null) {
            listener.onBackgroundScoreSaved(path);
        }
    }

    /** Called from C++ instead of opening one of the Qt widget dialogs. */
    public static void onNativeDialogRequested(String kind, String pageCode, String subPageCode, int ctxId) {
        Listener listener = sListener;
        android.util.Log.i("MSDLG", "java request kind=" + kind + " page=" + pageCode
                + " sub=" + subPageCode + " ctx=" + ctxId + " listener=" + (listener != null));
        if (listener != null) {
            listener.onNativeDialogRequested(kind, pageCode, subPageCode, ctxId);
        }
    }

    /** Dispatch a command:// URI on the engine's Qt thread. */
    public static native void dispatchCommand(String command);

    /** Tell the QML score canvas how many dp the native bottom chrome takes. */
    public static native void setBottomInsetDp(float dp);

    /** Tell the QML score canvas how many dp the system bars cover at the top. */
    public static native void setTopInsetDp(float dp);

    /** Tell the QML score canvas how many dp the system bars cover at the left. */
    public static native void setLeftInsetDp(float dp);

    /** Tell the QML score canvas how many dp the system bars cover at the right. */
    public static native void setRightInsetDp(float dp);

    /** Ask the Qt event loop to return so the score Activity can be destroyed. */
    public static native void shutdown();

    /** Close the current project (if any) and open the given file. */
    public static native void openScore(String path);

    /** Close the current project (if any) and create a new score from instrument ids. */
    public static native void newScore(String instrumentIds);

    /** Save the current score, creating a file under the given path if it has none. */
    public static native void saveScore(String fallbackPath);

    /** Change the engine's UI theme while it is running ("light"/"dark"). */
    public static native void applyTheme(String code);

    /** Show the palettes (0), properties (1) or layout (2) sheet. */
    public static native void openPanel(int tab);

    /** Close the sheet opened by openPanel (also from the back key). */
    public static native void closePanel();

    /** Tell the QML editor that the score was reloaded, so it refits the zoom. */
    public static native void notifyViewRefit();

    /** Build (or re-read) the form description of the open native dialog. */
    public static native String dialogForm(String kind, int ctxId, String pageCode, String subPageCode);

    /** Write one field change into the engine dialog; returns the updated form. */
    public static native String dialogChange(String kind, String fieldId, String valueJson);

    /** Press a dialog button (reset, previous/next staff, apply); returns the updated form. */
    public static native String dialogButton(String kind, String buttonId);

    /** Finish the engine dialog: commit the changes or roll them back. */
    public static native void dialogClose(String kind, boolean accept);
}
