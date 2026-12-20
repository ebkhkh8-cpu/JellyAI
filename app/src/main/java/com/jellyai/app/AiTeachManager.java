package com.jellyai.app;

import android.content.Context;
import androidx.work.Constraints;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

/** Initializes the built-in AiTeach workspace once per installation. */
public final class AiTeachManager {
    private AiTeachManager() {}

    public static void initialize(Context context) {
        Constraints constraints = new Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build();
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(AiTeachBootstrapWorker.class)
            .setConstraints(constraints)
            .addTag("aiteach-bootstrap")
            .build();
        WorkManager.getInstance(context.getApplicationContext())
            .enqueueUniqueWork("aiteach-bootstrap", ExistingWorkPolicy.KEEP, request);
    }
}
