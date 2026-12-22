/*
 * Copyright (C) 2012-2018 The Android Money Manager Ex Project Team
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.money.manager.ex.utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Color;

import com.money.manager.ex.R;

/**
 * Assisting the creation of notifications on and after Android 8.
 */

public class NotificationUtils {

    public static final String CHANNEL_ID_RECURRING = "notification_channel_recurring";
    public static final String CHANNEL_ID_REMOTEFILE = "notification_channel_remotefile";
    public static final String CHANNEL_ID_DOWNLOADING = "notification_channel_fileoperation_downloadin";
    public static final String CHANNEL_ID_UPLOADING = "notification_channel_fileoperation_uploadin";
    public static final String CHANNEL_ID_UPLOAD_COMPLETE = "notification_channel_fileoperation_complete";
    public static final String CHANNEL_ID_CONFLICT = "notification_channel_fileoperation_conflict";
    public static final String CHANNEL_ID_SYNC_IN_PROCESS = "notification_channel_syncing";

    private static int resolveChannelNameRes(String channelId) {
        if (CHANNEL_ID_RECURRING.equals(channelId)) {
            return R.string.notification_channel_recurring;
        } else if (CHANNEL_ID_REMOTEFILE.equals(channelId)) {
            return R.string.notification_channel_remotefile;
        } else if (CHANNEL_ID_DOWNLOADING.equals(channelId)) {
            return R.string.notification_channel_fileoperation_downloadin;
        } else if (CHANNEL_ID_UPLOADING.equals(channelId)) {
            return R.string.notification_channel_fileoperation_uploadin;
        } else if (CHANNEL_ID_UPLOAD_COMPLETE.equals(channelId)) {
            return R.string.notification_channel_fileoperation_complete;
        } else if (CHANNEL_ID_CONFLICT.equals(channelId)) {
            return R.string.notification_channel_fileoperation_conflict;
        } else if (CHANNEL_ID_SYNC_IN_PROCESS.equals(channelId)) {
            return R.string.notification_channel_syncing;
        }
        return 0;
    }

    private static int resolveChannelDescRes(String channelId) {
        if (CHANNEL_ID_RECURRING.equals(channelId)) {
            return R.string.notification_channel_recurring__description;
        } else if (CHANNEL_ID_REMOTEFILE.equals(channelId)) {
            return R.string.notification_channel_remotefile__description;
        } else if (CHANNEL_ID_SYNC_IN_PROCESS.equals(channelId)) {
            return R.string.notification_channel_syncing__description;
        }
        return 0;
    }

    public static void createNotificationChannel(Context context, String channelId) {
        if (context == null || channelId == null) {
            return;
        }

        int importance = NotificationManager.IMPORTANCE_DEFAULT;
        if (channelId.equals(CHANNEL_ID_SYNC_IN_PROCESS)) {
            importance = NotificationManager.IMPORTANCE_LOW; // avoid vibrate or beep
        }

        // Fix #3149: Avoid R.string reflection which breaks under R8 minification in release builds.
        int nameRes = resolveChannelNameRes(channelId);
        int descRes = resolveChannelDescRes(channelId);
        String channelName = nameRes != 0 ? context.getString(nameRes) : channelId;
        String channelDesc = descRes != 0 ? context.getString(descRes) : channelName;

        NotificationChannel channel = new NotificationChannel(
                channelId, channelName, importance);

        channel.setDescription(channelDesc);

        if (importance != NotificationManager.IMPORTANCE_LOW) {
            channel.enableLights(true);
            channel.setLightColor(Color.RED);
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{100, 200, 300, 400, 500, 400, 300, 200, 400});
        }

        NotificationManager notificationManager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.createNotificationChannel(channel);
        }
    }
}
