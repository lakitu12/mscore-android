/*
 * SPDX-License-Identifier: GPL-3.0-only
 * MuseScore-Studio-CLA-applies
 *
 * MuseScore Studio
 * Music Composition & Notation
 *
 * Copyright (C) 2026 MuseScore Limited and others
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License version 3 as
 * published by the Free Software Foundation.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package org.musescore.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Keeps a media-playback foreground service alive while AAudio is rendering,
 * so Android 17 does not silence USAGE_MEDIA when the app is in the background.
 *
 * The native side starts it when playback begins and stops it when playback
 * ends, from PlaybackController. Playback always starts from a user action
 * while the activity is visible, which grants the service while-in-use (WIU)
 * capabilities as API 37 requires for background playback.
 */
public final class PlaybackForegroundService extends Service {
    private static final String CHANNEL_ID = "musescore_playback";
    private static final int NOTIFICATION_ID = 1;

    private static final String ACTION_START = "org.musescore.android.PLAYBACK_START";
    private static final String ACTION_STOP = "org.musescore.android.PLAYBACK_STOP";

    /** Called from C++ via QJniObject when playback starts. */
    public static void start(Context context) {
        Intent intent = new Intent(context, PlaybackForegroundService.class);
        intent.setAction(ACTION_START);
        context.startForegroundService(intent);
    }

    /** Called from C++ via QJniObject when playback ends. */
    public static void stop(Context context) {
        Intent intent = new Intent(context, PlaybackForegroundService.class);
        intent.setAction(ACTION_STOP);
        context.stopService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        startForeground(NOTIFICATION_ID, buildNotification());
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "MuseScore playback", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Keeps score playback audible in the background");
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        // Tapping the notification brings the score back; no playback control
        // lives here because the app drives playback from its own UI.
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = open == null ? null
                : PendingIntent.getActivity(this, 0, open, flags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("MuseScore Studio")
                .setContentText("Playing score")
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE);
        if (contentIntent != null) {
            builder.setContentIntent(contentIntent);
        }
        return builder.build();
    }
}
