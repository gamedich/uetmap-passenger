package ru.uetmap.passenger.beta;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

final class MovementAlerts {
    static final String CHANNEL = "movement_alerts";
    static final String OPEN_MAP = "ru.uetmap.passenger.beta.action.OPEN_MAP_FROM_ALERT";
    private static final String OPT_IN = "opt_in", LAST = "last_checked", SNAPSHOT = "snapshot";
    private static final int JOB_ID = 31107;

    private MovementAlerts() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("movement_alerts_public_v1", Context.MODE_PRIVATE);
    }

    static String generation(Context context) {
        return prefs(context).getString(OPT_IN, null);
    }

    static NotificationManager manager(Context context) {
        return context.getSystemService(NotificationManager.class);
    }

    static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Движение транспорта",
                    NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Новые перекрытия и снятие перекрытий с карты УЭТ");
            NotificationManager nm = manager(context);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    static boolean canNotify(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = manager(context);
        if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = nm.getNotificationChannel(CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        return true;
    }

    static synchronized boolean enable(Context context) {
        ensureChannel(context);
        if (!canNotify(context)) return false;
        if (generation(context) != null) return true;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!prefs(context).edit().clear().putString(OPT_IN, UUID.randomUUID().toString()).commit()) return false;
        if (schedule(context, scheduler)) return true;
        prefs(context).edit().clear().commit();
        return false;
    }

    private static boolean schedule(Context context, JobScheduler scheduler) {
        if (scheduler == null) return false;
        try {
            return scheduler.schedule(new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, MovementJob.class))
                    .setPersisted(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60 * 1000L)
                    .build()) == JobScheduler.RESULT_SUCCESS;
        } catch (IllegalStateException | IllegalArgumentException e) {
            return false;
        }
    }

    static synchronized void restoreScheduling(Context context) {
        if (generation(context) == null || !canNotify(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(JOB_ID) == null) schedule(context, scheduler);
    }

    static synchronized void resetIfPermissionOff(Context context) {
        if (generation(context) != null && !canNotify(context)) {
            prefs(context).edit().remove(LAST).remove(SNAPSHOT).commit();
        }
    }

    static synchronized void disable(Context context) {
        prefs(context).edit().clear().commit();
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null) scheduler.cancel(JOB_ID);
        NotificationManager nm = manager(context);
        if (nm == null) return;
        for (StatusBarNotification item : nm.getActiveNotifications()) {
            if (item.getTag() != null && item.getTag().startsWith("movement_closure:")) {
                nm.cancel(item.getTag(), item.getId());
            }
        }
    }

    static synchronized void apply(Context context, String generation,
                                   Map<String, String> freshEntries, long now) throws JSONException {
        if (generation == null || !generation.equals(generation(context)) || !canNotify(context)) return;
        SharedPreferences store = prefs(context);
        long last = store.getLong(LAST, 0);
        Map<String, ClosureChanges.Entry> previous = new LinkedHashMap<>();
        try {
            JSONObject parsed = new JSONObject(store.getString(SNAPSHOT, "{}"));
            java.util.Iterator<String> keys = parsed.keys();
            while (keys.hasNext()) {
                String id = keys.next();
                JSONObject record = parsed.getJSONObject(id);
                previous.put(id, new ClosureChanges.Entry(record.getString("detail"), record.getLong("missing")));
            }
        } catch (JSONException corruptedLocalState) {
            previous.clear();
            last = 0;
        }
        ClosureChanges.Result result = ClosureChanges.compare(previous, last, freshEntries, now);
        JSONObject saved = new JSONObject();
        for (Map.Entry<String, ClosureChanges.Entry> entry : result.entries.entrySet()) {
            saved.put(entry.getKey(), new JSONObject().put("detail", entry.getValue().detail)
                    .put("missing", entry.getValue().missingSince));
        }
        // Persist before posting: retries and process death must not repeat old alerts.
        if (!store.edit().putString(SNAPSHOT, saved.toString()).putLong(LAST, now).commit()) return;
        for (ClosureChanges.Change change : result.changes) {
            if (!canNotify(context)) return;
            post(context, change);
        }
    }

    private static void post(Context context, ClosureChanges.Change change) {
        Intent open = new Intent(context, MainActivity.class).setAction(OPEN_MAP)
                .setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent target = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder notification = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL) : new Notification.Builder(context)
                        .setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE);
        notification.setSmallIcon(R.drawable.ic_movement_notification)
                .setContentTitle(change.appeared ? "Новое перекрытие" : "Перекрытие снято с карты")
                .setContentText(change.detail)
                .setStyle(new Notification.BigTextStyle().bigText(change.detail))
                .setContentIntent(target)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setCategory(Notification.CATEGORY_STATUS);
        try {
            NotificationManager nm = manager(context);
            if (nm != null) nm.notify("movement_closure:" + change.id, 0, notification.build());
        } catch (SecurityException ignored) {
            // Android may revoke permission after our last check.
        }
    }
}
