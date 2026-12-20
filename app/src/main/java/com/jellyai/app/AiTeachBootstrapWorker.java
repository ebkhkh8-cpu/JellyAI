package com.jellyai.app;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/**
 * Runs a small from-scratch neural language-model training proof of concept.
 * It updates trainable embedding/output weights and saves a resumable checkpoint.
 */
public final class AiTeachBootstrapWorker extends Worker {
    public AiTeachBootstrapWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull @Override
    public Result doWork() {
        try {
            Context context = getApplicationContext();
            AiTeachTinyLanguageModel.TrainingResult result =
                String[] examples = AiTeachConversationBridge.pending(context);
            AiTeachTinyLanguageModel.train(context, 1, examples);
            AiTeachConversationBridge.clearPending(context);

            SharedPreferences prefs = context.getSharedPreferences("aiteach_state", Context.MODE_PRIVATE);
            prefs.edit()
                .putBoolean("installed", true)
                .putString("status", "training_poc")
                .putString("workspace", new java.io.File(context.getFilesDir(), "aiteach").getAbsolutePath())
                .putLong("last_training_ms", System.currentTimeMillis())
                .putLong("training_steps", result.steps)
                .putFloat("last_loss", (float) result.averageLoss)
                .putInt("vocab_size", result.vocabSize)
                .putString("engine", "tiny_cbow_sgd_v1")
                .putInt("learned_dialogue_examples", examples.length)
                .apply();
            return Result.success();
        } catch (Exception error) {
            SharedPreferences prefs = getApplicationContext()
                .getSharedPreferences("aiteach_state", Context.MODE_PRIVATE);
            prefs.edit().putString("status", "training_error: " + error.getClass().getSimpleName()).apply();
            return Result.retry();
        }
    }
}
