package org.schabi.newpipe.player.helper;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.HttpDataSource;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

import java.io.IOException;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public class Http403RecoveryHelperTest {

    private static PlayQueueItem makeItem(final String url) {
        final StreamInfoItem infoItem = new StreamInfoItem(
                0, url, "Test Title", StreamType.VIDEO_STREAM);
        return Objects.requireNonNull(new SinglePlayQueue(infoItem).getItem());
    }

    private static HttpDataSource.InvalidResponseCodeException makeHttpStatusException(
            final int responseCode) {
        final DataSpec dataSpec = new DataSpec(Uri.EMPTY);
        return new HttpDataSource.InvalidResponseCodeException(
                responseCode,
                "HTTP " + responseCode,
                null,
                Collections.emptyMap(),
                dataSpec,
                new byte[0]);
    }

    private static PlaybackException makePlaybackException(final int errorCode,
                                                           final Throwable cause) {
        return new PlaybackException("Player error", cause, errorCode, 0L) {
        };
    }

    @Test
    public void isHttp403ErrorDirect403CauseReturnsTrue() {
        final PlaybackException error = makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                makeHttpStatusException(403));

        assertTrue(Http403RecoveryHelper.isHttp403Error(error));
    }

    @Test
    public void isHttp403ErrorNested403CauseReturnsTrue() {
        final PlaybackException error = makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                new IOException("wrapped", makeHttpStatusException(403)));

        assertTrue(Http403RecoveryHelper.isHttp403Error(error));
    }

    @Test
    public void isHttp403ErrorOtherHttpStatusCodesReturnsFalse() {
        assertFalse(Http403RecoveryHelper.isHttp403Error(makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                makeHttpStatusException(404))));
        assertFalse(Http403RecoveryHelper.isHttp403Error(makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                makeHttpStatusException(410))));
        assertFalse(Http403RecoveryHelper.isHttp403Error(makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                makeHttpStatusException(500))));
    }

    @Test
    public void isHttp403ErrorOtherErrorCodesOrMissingCauseReturnsFalse() {
        assertFalse(Http403RecoveryHelper.isHttp403Error(null));
        assertFalse(Http403RecoveryHelper.isHttp403Error(makePlaybackException(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                makeHttpStatusException(403))));
        assertFalse(Http403RecoveryHelper.isHttp403Error(makePlaybackException(
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                new IOException("not an http status exception"))));
    }

    @Test
    public void recordAttemptStopsAfterMaxConsecutiveRetries() {
        final AtomicLong clock = new AtomicLong(1_000L);
        final Http403RecoveryHelper helper =
                new Http403RecoveryHelper(2, 30_000L, clock::get);
        final PlayQueueItem item = makeItem("https://www.youtube.com/watch?v=VXhHZeIoUT4");

        assertTrue(helper.recordAttemptAndShouldRecover(item));
        clock.addAndGet(2_000L);
        assertTrue(helper.recordAttemptAndShouldRecover(item));
        clock.addAndGet(2_000L);
        assertFalse(helper.recordAttemptAndShouldRecover(item));
    }

    @Test
    public void recordAttemptResetsBudgetForDifferentItem() {
        final AtomicLong clock = new AtomicLong(1_000L);
        final Http403RecoveryHelper helper =
                new Http403RecoveryHelper(1, 30_000L, clock::get);
        final PlayQueueItem item1 = makeItem("https://www.youtube.com/watch?v=video1");
        final PlayQueueItem item2 = makeItem("https://www.youtube.com/watch?v=video2");

        assertTrue(helper.recordAttemptAndShouldRecover(item1));
        assertFalse(helper.recordAttemptAndShouldRecover(item1));

        assertTrue(helper.recordAttemptAndShouldRecover(item2));
        assertFalse(helper.recordAttemptAndShouldRecover(item2));
    }

    @Test
    public void recordAttemptResetsBudgetAfterCooldownWindow() {
        final AtomicLong clock = new AtomicLong(1_000L);
        final Http403RecoveryHelper helper =
                new Http403RecoveryHelper(2, 30_000L, clock::get);
        final PlayQueueItem item = makeItem("https://www.youtube.com/watch?v=VXhHZeIoUT4");

        assertTrue(helper.recordAttemptAndShouldRecover(item));
        clock.addAndGet(2_000L);
        assertTrue(helper.recordAttemptAndShouldRecover(item));
        clock.addAndGet(2_000L);
        assertFalse(helper.recordAttemptAndShouldRecover(item));

        // After healthy playback longer than the cooldown window, recovery is allowed again
        clock.addAndGet(30_000L);
        assertTrue(helper.recordAttemptAndShouldRecover(item));
    }

    @Test
    public void recordAttemptHandlesNegativeClockValues() {
        final AtomicLong clock = new AtomicLong(-50_000L);
        final Http403RecoveryHelper helper =
                new Http403RecoveryHelper(1, 30_000L, clock::get);
        final PlayQueueItem item = makeItem("https://www.youtube.com/watch?v=VXhHZeIoUT4");

        assertTrue(helper.recordAttemptAndShouldRecover(item));
        clock.addAndGet(5_000L);
        assertFalse(helper.recordAttemptAndShouldRecover(item));

        clock.addAndGet(30_000L);
        assertTrue(helper.recordAttemptAndShouldRecover(item));
    }

    @Test
    public void resetAllowsRecoveryAgainForSameItem() {
        final AtomicLong clock = new AtomicLong(1_000L);
        final Http403RecoveryHelper helper =
                new Http403RecoveryHelper(1, 30_000L, clock::get);
        final PlayQueueItem item = makeItem("https://www.youtube.com/watch?v=VXhHZeIoUT4");

        assertTrue(helper.recordAttemptAndShouldRecover(item));
        assertFalse(helper.recordAttemptAndShouldRecover(item));

        helper.reset();
        assertTrue(helper.recordAttemptAndShouldRecover(item));
    }
}
