package org.schabi.newpipe.player.helper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.upstream.HttpDataSource;

import org.schabi.newpipe.player.playqueue.PlayQueueItem;

import java.net.HttpURLConnection;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Detects HTTP 403 playback errors and tracks a bounded retry budget per {@link PlayQueueItem}
 * so the player can refresh expired or invalidated stream URLs without looping indefinitely.
 */
public final class Http403RecoveryHelper {
    public static final int DEFAULT_MAX_RETRIES = 2;
    public static final long DEFAULT_RETRY_RESET_WINDOW_MS = TimeUnit.SECONDS.toMillis(30);

    private static final int MAX_CAUSE_DEPTH = 16;

    private final int maxRetries;
    private final long retryResetWindowMs;
    @NonNull
    private final LongSupplier clockMillis;

    @Nullable
    private PlayQueueItem lastItem;
    private int consecutiveAttempts;
    private long lastAttemptTimeMs;

    public Http403RecoveryHelper() {
        this(DEFAULT_MAX_RETRIES, DEFAULT_RETRY_RESET_WINDOW_MS,
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    Http403RecoveryHelper(final int maxRetries,
                          final long retryResetWindowMs,
                          @NonNull final LongSupplier clockMillis) {
        this.maxRetries = maxRetries;
        this.retryResetWindowMs = retryResetWindowMs;
        this.clockMillis = clockMillis;
    }

    /**
     * Checks whether the given {@link PlaybackException} represents an HTTP 403 Forbidden error.
     *
     * @param error the playback exception reported by ExoPlayer
     * @return {@code true} if the error code is
     *         {@link PlaybackException#ERROR_CODE_IO_BAD_HTTP_STATUS} and its cause chain contains
     *         an {@link HttpDataSource.InvalidResponseCodeException} with HTTP status code 403
     */
    public static boolean isHttp403Error(@Nullable final PlaybackException error) {
        if (error == null || error.errorCode != PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            return false;
        }

        Throwable cause = error.getCause();
        for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (cause instanceof HttpDataSource.InvalidResponseCodeException) {
                final HttpDataSource.InvalidResponseCodeException httpException =
                        (HttpDataSource.InvalidResponseCodeException) cause;
                return httpException.responseCode == HttpURLConnection.HTTP_FORBIDDEN;
            }
            final Throwable nextCause = cause.getCause();
            if (nextCause == cause) {
                break;
            }
            cause = nextCause;
        }
        return false;
    }

    /**
     * Records an HTTP 403 recovery attempt for {@code item} and returns whether recovery should be
     * attempted.
     *
     * <p>The consecutive retry counter resets whenever playback moves to a different queue item or
     * when at least {@code retryResetWindowMs} have elapsed since the previous attempt (indicating
     * that a prior recovery succeeded and playback progressed).</p>
     *
     * @param item the currently playing {@link PlayQueueItem}
     * @return {@code true} if the player should refresh stream info and reload; {@code false} if
     *         the retry budget has been exhausted
     */
    public boolean recordAttemptAndShouldRecover(@NonNull final PlayQueueItem item) {
        final long nowMs = clockMillis.getAsLong();
        if (lastItem == null
                || item != lastItem
                || (nowMs - lastAttemptTimeMs) >= retryResetWindowMs) {
            lastItem = item;
            consecutiveAttempts = 0;
        }

        lastAttemptTimeMs = nowMs;
        if (consecutiveAttempts < maxRetries) {
            consecutiveAttempts++;
            return true;
        }
        return false;
    }

    /**
     * Clears tracked retry state (for example when initializing a new playback session).
     */
    public void reset() {
        lastItem = null;
        consecutiveAttempts = 0;
        lastAttemptTimeMs = 0L;
    }
}
