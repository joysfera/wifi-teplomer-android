package cz.pstehlik.wifiteplomer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.Log;
import android.widget.RemoteViews;

import androidx.annotation.RequiresApi;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WidgetProvider extends AppWidgetProvider {
    public static final String UPDATE_LIST = "UPDATE_LIST";

    private static final long UPDATE_INTERVAL_MS = 3 * 60 * 1000;

    // One-shot alarm, re-armed after every UPDATE_LIST (whether the screen is on or off), so exactly one is always pending.
    // ELAPSED_REALTIME (non-wakeup) never wakes the phone: if it comes due while the phone sleeps, it is delivered
    // right when the phone wakes up (screen on). Unlike the dynamically registered screen receiver, the alarm survives
    // death of the app process and is not delayed for cached apps (Android 14+), so it reliably refreshes the widget after unlock.
    public static void scheduleNextUpdate(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        alarmManager.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + UPDATE_INTERVAL_MS, myUpdateIntentAll(context));
        Log.d("WidgetProvider", "next update scheduled");
    }

    public static void cancelUpdates(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        alarmManager.cancel(myUpdateIntentAll(context));
        Log.d("WidgetProvider", "updates cancelled");
    }

    // automatic update requests (alarm, screen events) carry this extra and may be skipped if the data is fresh
    private static final String EXTRA_AUTO = "cz.pstehlik.wifiteplomer.AUTO";
    private static final long FRESH_ENOUGH_MS = 30 * 1000;   // skip auto update of a widget downloaded this recently
    private static final long MIN_AUTO_GAP_MS = 5 * 1000;    // skip auto update requested this soon after the previous one
    private static long lastAutoUpdate = 0;                  // SystemClock.elapsedRealtime() of the last auto update

    // update all widgets now (used after changing settings), never skipped
    public static void requestWidgetUpdate(Context context) {
        Intent in = new Intent(context, WidgetProvider.class);
        in.setAction(UPDATE_LIST);
        context.sendBroadcast(in);
    }

    // update all widgets unless their data is fresh (used on screen on / unlock)
    public static void requestAutoUpdate(Context context) {
        Intent in = new Intent(context, WidgetProvider.class);
        in.setAction(UPDATE_LIST);
        in.putExtra(EXTRA_AUTO, true);
        context.sendBroadcast(in);
    }

    private static PendingIntent myUpdateIntentAll(Context context) {
        Intent in = new Intent(context, WidgetProvider.class);
        in.setAction(UPDATE_LIST);
        in.putExtra(EXTRA_AUTO, true);
        Log.d("WidgetProvider", String.format("myUpdateIntentAll generated to refresh ALL widgets"));
        return PendingIntent.getBroadcast(context, 0, in, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // background threads for downloading on Android 12+ (each update gets its own thread, so a slow download
    // doesn't delay the next request beyond the broadcast time limit)
    private static final ExecutorService executor = Executors.newCachedThreadPool();

    // widget RemoteViews with the header and all click handlers, but without the list contents
    private static RemoteViews buildWidget(Context context, int appWidgetId) {
        RemoteViews widget = new RemoteViews(context.getPackageName(), widgetLayout(context));
        setWidgetIntents(context, widget, appWidgetId);
        return widget;
    }

    private static void setWidgetIntents(Context context, RemoteViews widget, int appWidgetId) {
        Intent clickIntent = new Intent(context, WidgetProvider.class).setAction("SABAKA_KLIK");
        clickIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        widget.setPendingIntentTemplate(R.id.temperatures,
            PendingIntent.getBroadcast(context, appWidgetId, clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));

        Intent cfgIntent = new Intent(context, LoginActivity.class);
        cfgIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        cfgIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        widget.setOnClickPendingIntent(R.id.configure,
            PendingIntent.getActivity(context, appWidgetId, cfgIntent, PendingIntent.FLAG_IMMUTABLE));

        widget.setOnClickPendingIntent(R.id.update_list,
            PendingIntent.getBroadcast(context, appWidgetId,
                new Intent(context, WidgetProvider.class)
                    .setAction(UPDATE_LIST)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                PendingIntent.FLAG_IMMUTABLE));

        widget.setTextViewText(R.id.last_update, formatHeader(context, appWidgetId));
    }

    static int widgetLayout(Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES ? R.layout.widget_night : R.layout.widget;
    }

    // header shows when the displayed data was actually downloaded, not when an update was requested
    private static String formatHeader(Context context, int appWidgetId) {
        long ts = AppWidgetViewsFactory.getLastSuccess(context, appWidgetId);
        if (ts <= 0) return context.getString(R.string.app_name);
        boolean today = DateUtils.isToday(ts);
        return context.getString(R.string.values_at) + new SimpleDateFormat(today ? " HH:mm" : " d.M. HH:mm").format(new Date(ts));
    }

    // Android 6-11 only: called by AppWidgetViewsFactory after fresh data was downloaded (also when the launcher itself asked for the data)
    static void refreshHeader(Context context, int appWidgetId) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return;
        RemoteViews partial = new RemoteViews(context.getPackageName(), widgetLayout(context));
        partial.setTextViewText(R.id.last_update, formatHeader(context, appWidgetId));
        AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(appWidgetId, partial);
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        Log.d("WidgetProvider", "onEnabled() => first widget instance added!");
/*
        // Enable timer and register screen receiver ONLY when the first widget is enabled
        scheduleNextUpdate(context);
        MyBroadcastReceiver.registerScreenReceiver(context);
 */
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {

        Log.d("WidgetProvider", "onUpdate(" + appWidgetIds.length + ") => widget added?");
        // this used to be in onEnabled() but that was not called everytime, unfortunately
        scheduleNextUpdate(context);
        MyBroadcastReceiver.registerScreenReceiver(context);
        // end of what used to be in onEnabled()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // rebuild from the rows in memory when possible (e.g. dark mode switched), download only the rest
            java.util.ArrayList<Integer> toDownload = new java.util.ArrayList<>();
            for (int id : appWidgetIds) {
                List<AppWidgetViewsFactory.DataEntry> cached = AppWidgetViewsFactory.getCachedEntries(id);
                if (cached != null) appWidgetManager.updateAppWidget(id, buildWidgetWithItems(context, id, cached));
                else toDownload.add(id);
            }
            if (!toDownload.isEmpty()) downloadAndUpdate(context, appWidgetManager, toIntArray(toDownload));
        } else {
            legacyUpdate(context, appWidgetManager, appWidgetIds);
        }

        super.onUpdate(context, appWidgetManager, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        final String action = (intent != null ? intent.getAction() : null);
        if (UPDATE_LIST.equals(action)) {
            int appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            boolean auto = intent.getBooleanExtra(EXTRA_AUTO, false);
            Log.d("WidgetProvider", "onReceive(UPDATE_LIST, " + appWidgetId + (auto ? ", auto)" : ")"));
            scheduleNextUpdate(context); // keep the alarm chain going even while the screen is off
            if (isScreenOn(context)) {
                MyBroadcastReceiver.registerScreenReceiver(context);
                if (auto) autoUpdateWidgets(context);
                else updateWidget(context, appWidgetId);
            }
            else {
                Log.d("WidgetProvider", "Screen is OFF so no updating necessary");
            }
        }
        else if ("SABAKA_KLIK".equals(action)) {
            String sensor = intent.getStringExtra("EXTRA_SABAKA_SENSOR");
            int appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            String url = AppWidgetViewsFactory.getTeplotyInfoUrl("profile.php", context, appWidgetId);
            if (sensor != null && !sensor.isEmpty()) {
                url = AppWidgetViewsFactory.getTeplotyInfoUrl("graph.php", context, appWidgetId) + "&sensor=" + sensor;
            }
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setData(Uri.parse(url));
            context.startActivity(i);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager, int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        Log.d("WidgetProvider", "AppWidgetOptionsChanged!");
/*
        // See the dimensions and
        Bundle options = appWidgetManager.getAppWidgetOptions(appWidgetId);

        // Get min width and height.
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);

        RemoteViews widget = new RemoteViews(context.getPackageName(), R.layout.widget);
        widget.setTextViewTextSize(R.id.last_update, TypedValue.COMPLEX_UNIT_SP, 32);
        widget.setTextViewTextSize(R.id.temperatures,TypedValue.COMPLEX_UNIT_SP, 24);
*/
        // Obtain appropriate widget and update it.
        ///appWidgetManager.updateAppWidget(appWidgetId, getRemoteViews(context, minWidth, minHeight));
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        Log.d("WidgetProvider", "onDisabled() => widget removed!");
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        super.onDeleted(context, appWidgetIds);
        Log.d("WidgetProvider", "onDeleted called for " + Arrays.toString(appWidgetIds));

        for (int appWidgetId : appWidgetIds) {
            // Clean up preferences for this widget ID
            SharedPreferences prefs = context.getSharedPreferences(AppWidgetViewsFactory.getWidgetPrefsName(appWidgetId), 0);
            prefs.edit().clear().apply();
            Log.d("WidgetProvider", "Deleted prefs for widget id " + appWidgetId);
        }

        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        ComponentName thisWidget = new ComponentName(context, WidgetProvider.class);
        int[] remainingWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget);

        if (remainingWidgetIds.length == 0) {
            Log.d("WidgetProvider", "Turning off alarm because this was the last instance");
            cancelUpdates(context);
            MyBroadcastReceiver.unregisterScreenReceiver(context);
        }
    }

    private boolean isScreenOn(Context context) {
        PowerManager mgr = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return (mgr != null) && mgr.isInteractive();
    }

    // Android 6-11: the list contents come from WidgetService, which the launcher binds and reads
    @SuppressWarnings("deprecation")
    private void legacyUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        Log.d("WidgetProvider", "legacyUpdate(" + Arrays.toString(appWidgetIds) +")");
        for (int appWidgetId : appWidgetIds) {
            RemoteViews widget = buildWidget(context, appWidgetId);
            Intent svcIntent = new Intent(context, WidgetService.class);
            svcIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            svcIntent.setData(Uri.parse(svcIntent.toUri(Intent.URI_INTENT_SCHEME)));
            widget.setRemoteAdapter(R.id.temperatures, svcIntent);
            appWidgetManager.updateAppWidget(appWidgetId, widget);
        }
    }

    // Android 12+: the rows are put directly into the widget's RemoteViews together with the header, in one update.
    // (Android 15+ would otherwise read WidgetService itself inside this process and re-send older RemoteViews,
    // overwriting a newer header; setRemoteAdapter(Intent) and notifyAppWidgetViewDataChanged() are deprecated.)
    @RequiresApi(Build.VERSION_CODES.S)
    private static RemoteViews buildWidgetWithItems(Context context, int appWidgetId, List<AppWidgetViewsFactory.DataEntry> entries) {
        RemoteViews widget = buildWidget(context, appWidgetId);
        widget.setRemoteAdapter(R.id.temperatures, AppWidgetViewsFactory.buildItems(context, appWidgetId, entries));
        return widget;
    }

    // Android 12+: download in a background thread, keeping the broadcast alive (goAsync) until the widgets are updated
    @RequiresApi(Build.VERSION_CODES.S)
    private void downloadAndUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        Log.d("WidgetProvider", "downloadAndUpdate(" + Arrays.toString(appWidgetIds) +")");
        final Context appContext = context.getApplicationContext();
        final PendingResult pendingResult = goAsync();
        executor.execute(() -> {
            try {
                for (int id : appWidgetIds) {
                    List<AppWidgetViewsFactory.DataEntry> entries = AppWidgetViewsFactory.loadEntries(appContext, id);
                    appWidgetManager.updateAppWidget(id, buildWidgetWithItems(appContext, id, entries));
                }
            } catch (Exception e) {
                Log.e("WidgetProvider", "widget update failed", e);
            } finally {
                if (pendingResult != null) pendingResult.finish();
            }
        });
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] a = new int[list.size()];
        for (int i = 0; i < a.length; i++) a[i] = list.get(i);
        return a;
    }
    // On unlock the overdue alarm, SCREEN_ON and USER_PRESENT all arrive within a few seconds. Update only widgets
    // that weren't downloaded successfully just now, so a later request still retries a download that failed
    // (e.g. because WiFi wasn't reconnected yet), but successful data isn't downloaded two or three times.
    private void autoUpdateWidgets(Context context) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastAutoUpdate < MIN_AUTO_GAP_MS) {
            Log.d("WidgetProvider", "auto update skipped, previous one was just now");
            return;
        }
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        long wallNow = System.currentTimeMillis();
        java.util.ArrayList<Integer> stale = new java.util.ArrayList<>();
        for (int id : appWidgetManager.getAppWidgetIds(new ComponentName(context, WidgetProvider.class))) {
            long age = wallNow - AppWidgetViewsFactory.getLastSuccess(context, id);
            if (age < 0 || age >= FRESH_ENOUGH_MS) stale.add(id);
        }
        if (stale.isEmpty()) {
            Log.d("WidgetProvider", "auto update skipped, all widgets are fresh");
            return;
        }
        lastAutoUpdate = now;
        updateWidgets(context, appWidgetManager, toIntArray(stale));
    }

    private void updateWidget(Context context, int appWidgetId) {
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        int[] appWidgetIds;
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            appWidgetIds = new int[]{appWidgetId};
        }
        else {
            ComponentName thisWidget = new ComponentName(context, WidgetProvider.class);
            appWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget);
        }
        Log.d("WidgetProvider", "updateWidget(" + appWidgetId + ")");
        updateWidgets(context, appWidgetManager, appWidgetIds);
    }

    @SuppressWarnings("deprecation")
    private void updateWidgets(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            downloadAndUpdate(context, appWidgetManager, appWidgetIds);
        } else {
            // full update first (it re-sets the remote adapter), only then tell the launcher to reload the list,
            // otherwise the full update may make the launcher drop the pending data-changed notification
            legacyUpdate(context, appWidgetManager, appWidgetIds);
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.temperatures);
        }
    }
}