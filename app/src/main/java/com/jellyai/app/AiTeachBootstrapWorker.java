package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * AiTeach bootstrap task. It prepares the on-device training workspace.
 * It deliberately does not claim to train model weights: the Transformer
 * training engine must be integrated and benchmarked before training starts.
 */
public final class AiTeachBootstrapWorker extends Worker {
    public AiTeachBootstrapWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override
    public Result doWork() {
        try {
            Context context = getApplicationContext();
            java.io.File root = new java.io.File(context.getFilesDir(), "aiteach");
            java.io.File datasets = new java.io.File(root, "datasets");
            java.io.File checkpoints = new java.io.File(root, "checkpoints");
            if ((!datasets.exists() && !datasets.mkdirs()) ||
                (!checkpoints.exists() && !checkpoints.mkdirs())) {
                return Result.retry();
            }

            SharedPreferences prefs = context.getSharedPreferences("aiteach_state", Context.MODE_PRIVATE);
            prefs.edit()
                .putBoolean("installed", true)
                .putString("status", "training_engine_pending")
                .putString("workspace", root.getAbsolutePath())
                .putLong("last_bootstrap_ms", System.currentTimeMillis())
                .apply();
            return Result.success();
        } catch (Exception error) {
            return Result.retry();
        }
    }
}
