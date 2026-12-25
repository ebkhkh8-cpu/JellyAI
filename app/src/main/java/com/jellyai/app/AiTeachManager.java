package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

/** Starts a single local bootstrap; new examples schedule further work explicitly. */
public final class AiTeachManager {
    private AiTeachManager() {}
    public static void initialize(Context context) {
        Context app=context.getApplicationContext();
        SharedPreferences state=app.getSharedPreferences("aiteach_state",Context.MODE_PRIVATE);
        if(state.getBoolean("installed",false))return;
        Constraints constraints=new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .setRequiresBatteryNotLow(true)
            .build();
        OneTimeWorkRequest first=new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class)
            .setConstraints(constraints).addTag("aiteach-training").build();
        WorkManager.getInstance(app).enqueueUniqueWork("aiteach-first-training",ExistingWorkPolicy.KEEP,first);
    }
}