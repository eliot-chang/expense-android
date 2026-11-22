package com.eliot.accountbook;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class BackupJobs extends JobService {
    private static final int DAILY = 810;
    private static final int CHANGED = 811;
    private static final int MANUAL = 812;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Integer, Future<?>> running = new HashMap<>();

    static boolean automatic(Context context) {
        return DropboxBackup.connected(context) && DropboxBackup.preferences(context).getBoolean("automatic", false);
    }

    static void configure(Context context, boolean enabled) {
        DropboxBackup.preferences(context).edit().putBoolean("automatic", enabled).apply();
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (enabled) {
            scheduler.schedule(job(context, DAILY).setPeriodic(TimeUnit.DAYS.toMillis(1)).build());
            changed(context);
        } else {
            scheduler.cancel(DAILY);
            scheduler.cancel(CHANGED);
        }
    }

    static void changed(Context context) {
        if (!automatic(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(CHANGED) == null) {
            scheduler.schedule(job(context, CHANGED).setMinimumLatency(TimeUnit.MINUTES.toMillis(2)).build());
        }
    }

    static void now(Context context) {
        if (!DropboxBackup.connected(context)) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.schedule(job(context, MANUAL).build());
    }

    static void disconnect(Context context) {
        DropboxBackup.disconnect(context);
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.cancel(DAILY);
        scheduler.cancel(CHANGED);
        scheduler.cancel(MANUAL);
    }

    private static JobInfo.Builder job(Context context, int id) {
        return new JobInfo.Builder(id, new ComponentName(context, BackupJobs.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        SharedPreferences state = DropboxBackup.preferences(this);
        String credential = state.getString("refresh", "");
        if (credential.isEmpty() || (params.getJobId() != MANUAL && !automatic(this))) return false;
        running.put(params.getJobId(), WORK.submit(() -> {
            boolean retry = false;
            String error = null;
            try {
                DropboxBackup.backup(this, credential);
            } catch (DropboxBackup.HttpFailure failure) {
                retry = failure.status == 429 || failure.status >= 500;
                error = retry ? "暫時無法連線至 Dropbox" : "請確認 Dropbox 授權與資料夾寫入權限";
            } catch (IOException unavailable) {
                retry = true;
                error = "網路或備份暫時不可用";
            } catch (Exception unavailable) {
                error = "請重新連結 Dropbox";
            }
            if (!Thread.currentThread().isInterrupted() && credential.equals(state.getString("refresh", ""))) {
                if (error == null) state.edit().putLong("lastSuccess", System.currentTimeMillis()).remove("lastError").apply();
                else state.edit().putString("lastError", error).apply();
            }
            boolean reschedule = retry;
            main.post(() -> {
                if (running.remove(params.getJobId()) != null) jobFinished(params, reschedule);
            });
        }));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Future<?> earlier = running.remove(params.getJobId());
        if (earlier != null) earlier.cancel(true);
        return DropboxBackup.connected(this) && (params.getJobId() == MANUAL || automatic(this));
    }
}
