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

import android.content.Context;
import android.media.midi.MidiDevice;
import android.media.midi.MidiDeviceInfo;
import android.media.midi.MidiManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The AMidi native API cannot enumerate or open a device by itself: it needs an
 * already open {@link MidiDevice}, which only exists after the asynchronous
 * {@link MidiManager#openDevice} call has reported back. Passing a
 * {@link MidiDeviceInfo} instead makes the native side read the object with the
 * wrong layout and crash, so this class does the Java half of the work.
 */
public final class MidiBridge {
    private MidiBridge() {
    }

    /** Separator for the packed device descriptions; device names do not contain tabs. */
    public static final String FIELD_SEPARATOR = "\t";

    /**
     * Describes every device the MidiService knows about, one string per device
     * as "id &lt;tab&gt; name &lt;tab&gt; output port count &lt;tab&gt; input port count".
     * The port counts are what tells an input device from an output device.
     */
    public static String[] deviceDescriptions(Context context) {
        MidiManager manager = manager(context);
        if (manager == null) {
            return new String[0];
        }

        MidiDeviceInfo[] infos = manager.getDevices();
        String[] out = new String[infos.length];
        for (int i = 0; i < infos.length; ++i) {
            MidiDeviceInfo info = infos[i];
            String name = info.getProperties().getString(MidiDeviceInfo.PROPERTY_NAME);
            if (name == null) {
                name = "";
            }
            out[i] = info.getId() + FIELD_SEPARATOR
                     + name + FIELD_SEPARATOR
                     + info.getOutputPortCount() + FIELD_SEPARATOR
                     + info.getInputPortCount();
        }
        return out;
    }

    /**
     * Opens the device with the given id and returns it, or null when it is
     * gone or could not be opened within the timeout.
     *
     * The caller is responsible for keeping the returned object alive: the
     * native connection lives inside it, and dropping the last reference closes
     * the device. Closing also needs an explicit {@link MidiDevice#close()}.
     */
    public static MidiDevice openDevice(Context context, int deviceId, int timeoutMs) {
        MidiManager manager = manager(context);
        if (manager == null) {
            return null;
        }

        MidiDeviceInfo info = findDevice(manager, deviceId);
        if (info == null) {
            return null;
        }

        final CountDownLatch latch = new CountDownLatch(1);
        final MidiDevice[] opened = new MidiDevice[1];

        // The callback has to land on a thread with a Looper; the native side
        // calls this from a worker thread, which has none.
        Handler handler = new Handler(Looper.getMainLooper());
        manager.openDevice(info, device -> {
            opened[0] = device;
            latch.countDown();
        }, handler);

        try {
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }

        return opened[0];
    }

    private static MidiManager manager(Context context) {
        if (context == null) {
            return null;
        }
        return (MidiManager) context.getSystemService(Context.MIDI_SERVICE);
    }

    private static MidiDeviceInfo findDevice(MidiManager manager, int deviceId) {
        for (MidiDeviceInfo info : manager.getDevices()) {
            if (info.getId() == deviceId) {
                return info;
            }
        }
        return null;
    }
}