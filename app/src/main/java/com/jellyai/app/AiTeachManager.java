package com.jellyai.app;

import android.content.Context;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import java.util.concurrent.TimeUnit;

/** Schedules small, resumable on-device AiTeach training sessions. */
public final class AiTeachManager {
    private AiTeachManager() {}

    public static void initialize(Context context) {
        Context app = context.getApplicationContext();
        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .build();

        OneTimeWorkRequest first = new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class)
            .setConstraints(constraints)
            .addTag("aiteach-training")
            .build();
        WorkManager.getInstance(app).enqueueUniqueWork(
            "aiteach-first-training", ExistingWorkPolicy.KEEP, first);

        PeriodicWorkRequest recurring = new PeriodicWorkRequest.Builder(
            AiTeachBootstrapWorker.class, 15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .addTag("aiteach-training")
            .build();
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            "aiteach-recurring-training", ExistingPeriodicWorkPolicy.KEEP, recurring);
    }
}
