package ru.uetmap.passenger.beta;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class MovementJob extends JobService {
    private static final String FEED = "https://uet-map.ru/api/closures/active";
    private static final int MAX_BYTES = 256 * 1024;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> running;
    // Accessed only from main thread, including the completion posted below.
    private JobParameters current;

    @Override public boolean onStartJob(JobParameters job) {
        String generation = MovementAlerts.generation(this);
        if (generation == null) return false;
        if (!MovementAlerts.canNotify(this)) {
            MovementAlerts.resetIfPermissionOff(this);
            return false;
        }
        current = job;
        running = worker.submit(() -> {
            try {
                Map<String, String> fresh = getSnapshot();
                if (!Thread.currentThread().isInterrupted())
                    MovementAlerts.apply(this, generation, fresh, System.currentTimeMillis());
            } catch (Exception failedSnapshot) {
                Log.w("UetMovementJob", "Closure snapshot was not applied: "
                        + failedSnapshot.getClass().getSimpleName());
            } finally {
                new android.os.Handler(getMainLooper()).post(() -> {
                    if (current != job) return;
                    current = null;
                    running = null;
                    jobFinished(job, false);
                });
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters job) {
        if (current == job) {
            current = null;
            if (running != null) running.cancel(true);
            running = null;
        }
        return false; // Try again at the regular interval.
    }

    @Override public void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private static Map<String, String> getSnapshot() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(FEED).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Cache-Control", "no-cache, no-store");
            if (conn.getResponseCode() != 200) throw new IOException("Unexpected response");
            if (!FeedFreshness.accepts(conn.getContentType(), conn.getHeaderField("Date"),
                    conn.getHeaderField("Age"), System.currentTimeMillis()))
                throw new IOException("Stale or non-JSON response");
            byte[] buffer = new byte[8192];
            try (InputStream input = conn.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted() || output.size() + n > MAX_BYTES)
                        throw new IOException("Snapshot interrupted or too large");
                    output.write(buffer, 0, n);
                }
                return ClosureSnapshot.parse(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            conn.disconnect();
        }
    }
}
