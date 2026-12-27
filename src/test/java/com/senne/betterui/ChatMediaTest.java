package com.senne.betterui;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(60)
class ChatMediaTest {
    private static final int UNPUBLISHED = 2;
    private static final int MORE_THAN_THE_WORKERS = 8;
    private static final long BLOCKED_MILLIS = 200;

    private final ExecutorService callers = Executors.newCachedThreadPool();

    @AfterEach
    void stopCallers() {
        callers.shutdownNow();
    }

    @ParameterizedTest
    @CsvSource({
            "64, 64, 1, 512, 1",
            "1024, 256, 1, 512, 0.5",
            "512, 512, 1, 512, 1",
            "5120, 1440, 1, 512, 0.1",
            "1440, 5120, 1, 512, 0.1",
            "128, 96, 60, 64, 0.5",
            "498, 280, 40, 512, 1"
    })
    void imagesShrinkToTheirLongestSide(int width, int height, int frames, int maxSide, double expected) {
        assertEquals(expected, ChatMedia.scale(width, height, frames, maxSide));
    }

    @Test
    void longAnimationsShrinkUntilTheyFitInMemory() {
        double scale = ChatMedia.scale(498, 498, 300, 512);
        assertTrue(scale < 1);
        long memory = ChatMedia.memory((int) (498 * scale), (int) (498 * scale), 300);
        assertTrue(memory > 31L << 20 && memory <= 32L << 20, "memory " + memory);
    }

    @ParameterizedTest
    @EnumSource(ChatMedia.Lane.class)
    void aFullLaneDoesNotHoldUpTheWorkersOfTheOther(ChatMedia.Lane full) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        List<Future<?>> waiting = new ArrayList<>();
        try {
            for (int task = 0; task < MORE_THAN_THE_WORKERS; task++) {
                waiting.add(full.workers.submit(() -> await(release)));
            }
            Future<String> next = full.workers.submit(() -> "late");
            assertEquals("loaded", finish(other(full).workers.submit(() -> "loaded")));
            assertBlocked(next);
        } finally {
            release.countDown();
        }
        for (Future<?> task : waiting) {
            finish(task);
        }
    }

    @ParameterizedTest
    @EnumSource(ChatMedia.Lane.class)
    void unpublishedImagesHoldUpOnlyTheirOwnLane(ChatMedia.Lane full) throws Exception {
        for (int image = 0; image < UNPUBLISHED; image++) {
            assertDecoded(decode(full, bytes -> bytes.length));
        }
        Future<Integer> next = decode(full, bytes -> bytes.length);
        try {
            assertBlocked(next);
            assertDecoded(decode(other(full), bytes -> bytes.length));
            other(full).published();
            assertBlocked(next);
        } finally {
            full.published();
        }
        assertDecoded(next);
        for (int image = 0; image < UNPUBLISHED; image++) {
            full.published();
        }
    }

    @ParameterizedTest
    @EnumSource(ChatMedia.Lane.class)
    void aFailedDecodeLeavesRoomForTheNext(ChatMedia.Lane lane) throws Exception {
        for (int image = 0; image <= UNPUBLISHED; image++) {
            Future<Integer> failed = decode(lane, bytes -> {
                throw new IOException("Not an image");
            });
            ExecutionException reported = assertThrows(ExecutionException.class, () -> finish(failed));
            assertInstanceOf(IOException.class, reported.getCause());
        }
        assertDecoded(decode(lane, bytes -> bytes.length));
        lane.published();
    }

    @ParameterizedTest
    @EnumSource(ChatMedia.Lane.class)
    void aLaneDecodesOneImageAtATimeWithoutTheOtherWaiting(ChatMedia.Lane busy) throws Exception {
        CountDownLatch decoding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<Integer> first = decode(busy, bytes -> {
            decoding.countDown();
            await(release);
            return bytes.length;
        });
        Future<Integer> second;
        try {
            assertTrue(decoding.await(10, TimeUnit.SECONDS));
            second = decode(busy, bytes -> bytes.length);
            assertBlocked(second);
            assertDecoded(decode(other(busy), bytes -> bytes.length));
            other(busy).published();
        } finally {
            release.countDown();
        }
        assertDecoded(first);
        assertDecoded(second);
        busy.published();
        busy.published();
    }

    @Test
    void imagesOnScreenAndPreloadsAreCountedApart() throws Exception {
        Field pending = field("pending");
        Field preloading = field("preloading");
        int originalPending = pending.getInt(null);
        int originalPreloading = preloading.getInt(null);
        try {
            pending.setInt(null, Integer.MAX_VALUE);
            preloading.setInt(null, 0);
            assertTrue(ChatMedia.canPreload());

            pending.setInt(null, 0);
            Method count = ChatMedia.class.getDeclaredMethod("count", ChatMedia.Lane.class, int.class);
            count.setAccessible(true);
            for (int emote = 0; emote < EmotePreload.MAX_LOADING; emote++) {
                assertTrue(ChatMedia.canPreload());
                count.invoke(null, ChatMedia.Lane.PRELOAD, 1);
            }
            assertFalse(ChatMedia.canPreload());
            assertEquals(0, pending.getInt(null));

            count.invoke(null, ChatMedia.Lane.SCREEN, 1);
            assertEquals(1, pending.getInt(null));
            assertEquals(EmotePreload.MAX_LOADING, preloading.getInt(null));
        } finally {
            pending.setInt(null, originalPending);
            preloading.setInt(null, originalPreloading);
        }
    }

    private Future<Integer> decode(ChatMedia.Lane lane, ChatMediaStore.Decoder<Integer> decoder) {
        return callers.submit(() -> lane.limited(decoder).decode(new byte[1]));
    }

    private static ChatMedia.Lane other(ChatMedia.Lane lane) {
        return lane == ChatMedia.Lane.SCREEN ? ChatMedia.Lane.PRELOAD : ChatMedia.Lane.SCREEN;
    }

    private static <T> T finish(Future<T> task) throws Exception {
        return task.get(10, TimeUnit.SECONDS);
    }

    private static void assertDecoded(Future<Integer> image) throws Exception {
        Integer bytes = finish(image);
        assertEquals(1, bytes.intValue());
    }

    private static void assertBlocked(Future<?> task) {
        assertThrows(TimeoutException.class, () -> task.get(BLOCKED_MILLIS, TimeUnit.MILLISECONDS));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = ChatMedia.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
