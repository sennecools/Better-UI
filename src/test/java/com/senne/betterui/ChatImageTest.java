package com.senne.betterui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntBinaryOperator;
import java.util.stream.IntStream;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatImageTest {
    private static final int CLEAR = 0;
    private static final int RED = 0xFFFF0000;
    private static final int GREEN = 0xFF00FF00;
    private static final int BLUE = 0xFF0000FF;
    private static final int[] PALETTE = {CLEAR, RED, GREEN, BLUE};

    private static final int KEEP = 1;
    private static final int TO_BACKGROUND = 2;
    private static final int TO_PREVIOUS = 3;

    private static final int BLENDED = 0;
    private static final int CLEARED = 1;
    private static final int REPLACED = 2;

    // Written by ImageMagick with libwebp.
    private static final byte[] WEBP_LOSSY = base64("UklGRj4AAABXRUJQVlA4IDIAAADQAQCdASoQAAwAAMASJaACdLoB+AADsAD+8ql//mXny0L5aF/zLz/7Gb9Gb9Gb+soAAA==");
    private static final byte[] WEBP_LOSSLESS = base64("UklGRiAAAABXRUJQVlA4TBQAAAAvB0ABEAcQ/Y8CBgCC8L9tIqL/IQ==");
    private static final byte[] WEBP_LOSSY_ALPHA = base64("UklGRmIAAABXRUJQVlA4WAoAAAAQAAAADwAADwAAQUxQSAoAAAABB1DAiAhERP8DVlA4IDIAAADQAQCdASoQABAAAUAmJaACdLoB+AADsAD+6SIf+8+fufP3Pn/Rn/+U/fI4/kcf/KBAAA==");
    private static final byte[] WEBP_ANIMATED = base64("UklGRoQAAABXRUJQVlA4WAoAAAACAAAABQAAAwAAQU5JTQYAAAD/////AABBTk1GKAAAAAAAAAAAAAUAAAMAAGQAAAJWUDhMDwAAAC8FwAAABxDR//4HIqL/AQBBTk1GKAAAAAAAAAAAAAUAAAMAAGQAAABWUDhMDwAAAC8FwAAABxD9j/4HIqL/AQA=");
    private static final byte[] WEBP_TRANSFORMED = base64("UklGRi4AAABXRUJQVlA4TCEAAAAvD8ADALkyRPQ/doUoRPQ/QKRtU3b/qgdP5yBiArAO9R8A");
    private static final byte[] WEBP_CODE_GROUPS = base64("UklGRk4BAABXRUJQVlA4TEEBAAAvP8AHAB8QAoIi/0cTCKSwzZ7/YDxhCASS9tceIiJCR6QAhpXZ4k7xn1XjThHR/0CdgIb2X+Up90+xD8W/K9aI6H/oZHGDblgHgrGfI3hZXUsI+IQAe8p9+8B4lEjcyr1ZRBIXfDfF1ijqz9pd5ZKllMxfm6LT6itAi/b3gaaD1lCK/2vhCn6bksWxkUh6w0JrOezHdTXxmF4Geq8lV3/D7ElkqX3jlPKWkolNo7DCRvRPNVWJZjqeazBteFSu35mPeAon6UVPPH9Uj5gDO759A9fHjdJx3uw/ZQ7IEcKZ/5ffuacVJ7G2ck+oSIRrv34qEUQmH4TpNxVKeu9/Tz+1t9/2uapvRTtWyYb8TNQdnjDR+prwWKcP3WkaMyIcgiMICEAjL1WOLvJRV+e7dsR2S7Mlt6Vr4zav0fYVt8GcmgoA");

    // Written by Pillow with libwebp: offsets, both ways of blending, both disposals and the delays 50, 10, 120 and 30.
    private static final byte[] WEBP_ENCODED = base64("UklGRgQBAABXRUJQVlA4WAoAAAASAAAABwAABQAAQU5JTQYAAAAAAAAAAABBTk1GKAAAAAAAAAAAAAcAAAUAADIAAAJWUDhMDwAAAC8HQAEABxD9j/4HIqL/AQBBTk1GKAAAAAEAAAEAAAIAAAEAAAoAAABWUDhMDwAAAC8CQAAAB9D/iP4HIqL/AQBBTk1GOAAAAAAAAAAAAAcAAAUAAHgAAAJWUDhMIAAAAC8HQAEQFzD/ISAo8n+0+Q/4gCDbpohDvOslIvrfA0h3QU5NRjgAAAABAAABAAADAAACAAAeAAACVlA4TB8AAAAvA4AAEBcQ8y8gKPJ/tPkP+EBB2gZM9/xbmOyI/sc4AA==");

    // Written by ImageMagick, with the disposals 0, 1, 2, 3 and 1 and the delays 5, 1, 12, 3 and 10.
    private static final byte[] GIF_ANIMATED = base64("R0lGODlhCAAGAPAAAP8AAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQABQAAACwAAAAACAAGAAACBoSPqct9BQAh+QQEAQAAACwBAAEAAgACAIAA/wAAAAACAoRRACH5BAgMAAAALAMAAgACAAIAgAAA/wAAAAIChFEAIfkEDAMAAAAsBQAFAAMAAQCAAP8AAAAAAgKECwAh+QQECgAAACwAAAAAAQABAIAAAP8AAAACAkQBADs=");

    @Test
    void pngKeepsTransparency() throws IOException {
        BufferedImage source = new BufferedImage(3, 2, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, 0x80FF0000);
        source.setRGB(2, 1, BLUE);

        ChatImage.Animation image = ChatImage.decode(encode(source, "png"));

        assertSize(3, 2, image);
        assertEquals(1, image.frames().size());
        assertRow(image, 0, 0, 0x80FF0000, CLEAR, CLEAR);
        assertRow(image, 0, 1, CLEAR, CLEAR, BLUE);
    }

    @Test
    void palettePngBecomesArgb() throws IOException {
        IndexColorModel palette = new IndexColorModel(2, 4, PALETTE, 0, true, 0, DataBuffer.TYPE_BYTE);
        BufferedImage source = new BufferedImage(4, 1, BufferedImage.TYPE_BYTE_BINARY, palette);
        source.getRaster().setPixels(0, 0, 4, 1, new int[]{0, 1, 2, 3});

        assertRow(ChatImage.decode(encode(source, "png")), 0, 0, PALETTE);
    }

    @Test
    void jpegBecomesOpaqueArgb() throws IOException {
        ChatImage.Animation image = ChatImage.decode(encode(filled(20, 10, 0x3366CC), "jpeg"));

        assertSize(20, 10, image);
        assertColor(0xFF3366CC, image.frames().getFirst().getRGB(10, 5));
    }

    @Test
    void lossyWebp() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_LOSSY);

        assertSize(16, 12, image);
        assertEquals(1, image.frames().size());
        assertColor(0xFF3366CC, image.frames().getFirst().getRGB(5, 5));
    }

    @Test
    void losslessWebpKeepsTransparency() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_LOSSLESS);

        assertSize(8, 6, image);
        assertEquals(0x80FF0000, image.frames().getFirst().getRGB(7, 5));
    }

    @Test
    void lossyWebpKeepsTransparency() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_LOSSY_ALPHA);

        assertSize(16, 16, image);
        assertColor(0x8000FF00, image.frames().getFirst().getRGB(5, 5));
    }

    @Test
    void encodedWebpPlaysEveryFrame() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_ENCODED);

        assertSize(8, 6, image);
        assertEquals(4, image.frames().size());
        assertFrame(image, 0, "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR");
        assertFrame(image, 1, "RRRRRRRR", "RRRRRRRR", "RRGGGRRR", "RRGGGRRR", "RRRRRRRR", "RRRRRRRR");
        assertFrame(image, 2, "........", "........", "..BB....", "..BB....", "........", "......GG");
        assertFrame(image, 3, "........", "........", "..BB....", "........", "....RR..", "......GG");
        // The second frame declares 10 ms, which is slowed down.
        int[] starts = {0, 50, 150, 270, 300};
        for (int i = 1; i < starts.length; i++) {
            assertEquals(i - 1, image.frameAt(starts[i] - 1));
            assertEquals(i % 4, image.frameAt(starts[i]));
        }
    }

    @Test
    void webpDrawsFramesAtTheirOffsets() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(6, 5)
                .frame(0, 0, 6, 5, BLENDED, 50, RED)
                .frame(2, 4, 3, 1, BLENDED, 50, GREEN)
                .frame(4, 2, 2, 3, BLENDED, 50, BLUE)
                .bytes());

        assertSize(6, 5, image);
        assertEquals(3, image.frames().size());
        assertFrame(image, 0, "RRRRRR", "RRRRRR", "RRRRRR", "RRRRRR", "RRRRRR");
        assertFrame(image, 1, "RRRRRR", "RRRRRR", "RRRRRR", "RRRRRR", "RRGGGR");
        assertFrame(image, 2, "RRRRRR", "RRRRRR", "RRRRBB", "RRRRBB", "RRGGBB");
    }

    @Test
    void webpFramesBlendOrReplace() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(4, 1)
                .frame(0, 0, 4, 1, BLENDED, 50, RED)
                .frame(0, 0, 2, 1, BLENDED, 50, CLEAR)
                .frame(0, 0, 2, 1, BLENDED, 50, 0x800000FF)
                .frame(0, 0, 2, 1, REPLACED, 50, 0x800000FF)
                .frame(2, 0, 2, 1, REPLACED, 50, CLEAR)
                .bytes());

        assertRow(image, 1, 0, RED, RED, RED, RED);
        assertColor(0xFF7F0080, image.frames().get(2).getRGB(0, 0));
        assertRow(image, 3, 0, 0x800000FF, 0x800000FF, RED, RED);
        assertRow(image, 4, 0, 0x800000FF, 0x800000FF, CLEAR, CLEAR);
    }

    @Test
    void webpClearsOneFrameOnly() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(6, 1)
                .frame(0, 0, 6, 1, BLENDED, 50, RED)
                .frame(2, 0, 2, 1, BLENDED | CLEARED, 50, GREEN)
                .frame(4, 0, 1, 1, REPLACED | CLEARED, 50, BLUE)
                .frame(0, 0, 1, 1, BLENDED, 50, GREEN)
                .bytes());

        assertFrame(image, 1, "RRGGRR");
        assertFrame(image, 2, "RR..BR");
        assertFrame(image, 3, "GR...R");
    }

    @Test
    void webpStartsTransparentWhateverItsBackground() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(4, 1).frame(2, 0, 1, 1, BLENDED, 50, RED).bytes());

        assertRow(image, 0, 0, CLEAR, CLEAR, RED, CLEAR);
    }

    @Test
    void webpMixesLossyFramesWithAndWithoutAlpha() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(20, 16)
                .image(0, 0, 16, 12, REPLACED, 50, chunk(WEBP_LOSSY, "VP8 "))
                .image(4, 0, 16, 16, BLENDED, 50, join(chunk(WEBP_LOSSY_ALPHA, "ALPH"), chunk(WEBP_LOSSY_ALPHA, "VP8 ")))
                .frame(0, 0, 2, 2, BLENDED, 50, RED)
                .bytes());

        assertEquals(CLEAR, image.frames().getFirst().getRGB(18, 14));
        BufferedImage last = image.frames().get(2);
        assertEquals(RED, last.getRGB(1, 1));
        assertColor(0xFF3366CC, last.getRGB(2, 8));
        assertColor(0xFF19B266, last.getRGB(10, 6));
        assertColor(0x8000FF00, last.getRGB(18, 14));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void webpAppliesUncompressedAlpha(int filter) throws IOException {
        int[][] alpha = new int[16][16];
        byte[] stored = new byte[1 + 256];
        stored[0] = (byte) (filter << 2);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                alpha[y][x] = noise(x, y) & 0xFF;
                int left = x > 0 ? alpha[y][x - 1] : y > 0 ? alpha[y - 1][x] : 0;
                int above = y > 0 ? alpha[y - 1][x] : left;
                int gradient = x > 0 && y > 0 ? Math.clamp(left + above - alpha[y - 1][x - 1], 0, 255) : left;
                stored[1 + y * 16 + x] = (byte) (alpha[y][x] - new int[]{0, left, above, gradient}[filter]);
            }
        }
        byte[] image = join(chunk("ALPH", stored), chunk(WEBP_LOSSY_ALPHA, "VP8 "));

        BufferedImage frame = ChatImage.decode(new Webp(16, 16).image(0, 0, 16, 16, REPLACED, 50, image).bytes()).frames().getFirst();

        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                assertEquals(alpha[y][x], frame.getRGB(x, y) >>> 24, x + "," + y);
            }
        }
        byte[] cutOff = join(chunk("ALPH", Arrays.copyOf(stored, 256)), chunk(WEBP_LOSSY_ALPHA, "VP8 "));
        assertRejected("Malformed WebP ALPH chunk", new Webp(16, 16).image(0, 0, 16, 16, REPLACED, 50, cutOff).bytes());
    }

    @ParameterizedTest
    @CsvSource({"0, 100", "10, 100", "11, 11", "16, 16", "33, 33", "16777215, 16777215"})
    void veryShortWebpDelaysAreSlowedDown(int declared, int millis) throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(1, 1)
                .frame(0, 0, 1, 1, BLENDED, declared, RED).frame(0, 0, 1, 1, BLENDED, 100, GREEN).bytes());

        assertEquals(0, image.frameAt(millis - 1));
        assertEquals(1, image.frameAt(millis));
        assertEquals(1, image.frameAt(millis + 99));
        assertEquals(0, image.frameAt(millis + 100));
    }

    @Test
    void losslessWebpWithTransforms() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_TRANSFORMED);

        assertSize(16, 16, image);
        assertPixels(image, (x, y) -> x * 7 << 16 | y * 7 << 8 | (x + y) * 3);
    }

    @Test
    void losslessWebpWithCodeGroups() throws IOException {
        ChatImage.Animation image = ChatImage.decode(WEBP_CODE_GROUPS);

        assertSize(64, 32, image);
        assertPixels(image, (x, y) -> x < 32 ? noise(x, y) % 2 << 16 : 0x40 + noise(x, y) % 2);
    }

    @Test
    void cutOffWebpIsRejected() {
        assertRejected("WebP is cut off", Arrays.copyOf(WEBP_LOSSY, WEBP_LOSSY.length / 2));
        assertRejected("WebP is cut off", Arrays.copyOf(WEBP_CODE_GROUPS, WEBP_CODE_GROUPS.length / 2));
    }

    @Test
    void webpAppliesEachTransformOnce() {
        assertRejected("WebP repeats a transform", losslessHeader("1 01 1 01"));
    }

    @Test
    void webpCodeGroupsAreLimited() {
        assertEquals(2600, ChatWebp.MAX_CODE_GROUPS);
        assertRejected("WebP has 2601 code groups", codeGroupsHeader("00010100", "01010000"));
        // One group fewer passes the limit, after which the missing codes are noticed.
        assertRejected("Malformed image", codeGroupsHeader("11100100", "01010000"));
    }

    @Test
    void webpDecodesOnAThreadWithoutTheModClassLoader() throws Exception {
        Throwable[] failure = new Throwable[1];
        Thread worker = new Thread(() -> {
            try {
                assertSize(16, 12, ChatImage.decode(WEBP_LOSSY));
            } catch (Throwable thrown) {
                failure[0] = thrown;
            }
        });
        worker.setContextClassLoader(ClassLoader.getPlatformClassLoader());
        worker.start();
        worker.join();

        assertNull(failure[0]);
    }

    @Test
    void webpChunksMustMatchTheCanvas() {
        // Both the lossy bitstream and the lossless one declare 16383x16383 inside a small canvas.
        byte[] lossy = WEBP_LOSSY_ALPHA.clone();
        int frame = indexOf(lossy, "VP8 ") + 8;
        ByteBuffer.wrap(lossy).putInt(frame + 6, 0xFF3FFF3F);
        assertRejected("Malformed WebP VP8  chunk", lossy);

        byte[] lossless = WEBP_ANIMATED.clone();
        ByteBuffer.wrap(lossless).putInt(indexOf(lossless, "VP8L") + 9, 0xFFFFFF0F);
        assertRejected("Malformed WebP VP8L chunk", lossless);
    }

    @Test
    void webpChecksEveryFrame() {
        byte[] pixel = solid(1, 1, RED);
        assertLaterFrameRejected("Malformed WebP VP8L chunk", solid(4096, 4096, RED));
        assertLaterFrameRejected("Malformed WebP VP8  chunk", chunk(WEBP_LOSSY, "VP8 "));
        assertLaterFrameRejected("Malformed WebP VP8L chunk", join(pixel, pixel));
        assertLaterFrameRejected("Malformed WebP ALPH chunk", join(chunk("ALPH", new byte[2]), chunk("ALPH", new byte[2]), pixel));
        assertLaterFrameRejected("WebP repeats a transform", chunk(losslessHeader("1 01 1 01"), "VP8L"));
        assertLaterFrameRejected("WebP has 2601 code groups", chunk(codeGroupsHeader("00010100", "01010000"), "VP8L"));
    }

    @ParameterizedTest
    @CsvSource({"0, 0, 5, 1", "0, 0, 1, 4", "2, 0, 3, 1", "0, 2, 1, 2", "4, 0, 1, 1", "33554430, 33554430, 1, 1", "0, 0, 16777216, 16777216"})
    void webpFramesMustLieInsideTheCanvas(int x, int y, int width, int height) {
        assertRejected("WebP frame lies outside the canvas", new Webp(4, 3)
                .frame(0, 0, 4, 3, BLENDED, 50, RED)
                .image(x, y, width, height, BLENDED, 50, solid(1, 1, GREEN))
                .bytes());
    }

    @Test
    void cutOffAnimatedWebpIsRejected() {
        byte[] image = new Webp(4, 4).frame(0, 0, 4, 4, BLENDED, 50, RED).frame(0, 0, 2, 2, BLENDED, 50, GREEN).bytes();
        int second = new String(image, StandardCharsets.ISO_8859_1).lastIndexOf("ANMF");
        for (int length = second + 1; length < image.length; length++) {
            byte[] cutOff = Arrays.copyOf(image, length);
            assertThrows(IOException.class, () -> ChatImage.decode(cutOff), "Cut off at " + length);
        }
        assertRejected("Malformed WebP ANMF chunk", Arrays.copyOf(image, second + 30));
        assertRejected("WebP has no frames", Arrays.copyOf(image, indexOf(image, "ANMF")));
    }

    @Test
    void webpWithTooManyFramesShowsItsFirst() throws IOException {
        Webp webp = new Webp(4, 1).frame(2, 0, 1, 1, BLENDED | CLEARED, 50, RED);
        for (int i = 1; i < ChatImage.MAX_FRAMES; i++) {
            webp.frame(0, 0, 1, 1, BLENDED, 50, GREEN);
        }
        assertEquals(ChatImage.MAX_FRAMES, ChatImage.decode(webp.bytes()).frames().size());

        ChatImage.Animation image = ChatImage.decode(webp.frame(0, 0, 1, 1, BLENDED, 50, BLUE).bytes());

        assertEquals(1, image.frames().size());
        assertRow(image, 0, 0, CLEAR, CLEAR, RED, CLEAR);
    }

    @Test
    void webpWithTooManyPixelsShowsItsFirstFrame() throws IOException {
        Webp webp = new Webp(4096, 1024).frame(4094, 1022, 2, 2, BLENDED, 50, RED);
        for (int i = 0; i < 8; i++) {
            webp.frame(0, 0, 4096, 1024, BLENDED, 50, GREEN);
        }

        ChatImage.Animation image = ChatImage.decode(webp.bytes());

        assertEquals(1, image.frames().size());
        assertSize(4096, 1024, image);
        assertEquals(RED, image.frames().getFirst().getRGB(4095, 1023));
        assertEquals(CLEAR, image.frames().getFirst().getRGB(0, 0));
    }

    @ParameterizedTest
    @CsvSource({"1024, 2", "1025, 1"})
    void animatedWebpWithAHugeCanvasShowsItsFirstFrame(int height, int frames) throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Webp(4096, height)
                .frame(0, 0, 4096, height, BLENDED, 50, RED).frame(0, 0, 1, 1, BLENDED, 50, GREEN).bytes());

        assertEquals(frames, image.frames().size());
        assertEquals(RED, image.frames().getFirst().getRGB(0, 0));
    }

    @Test
    void webpOverALimitStillNeedsAGoodFirstFrame() {
        Webp webp = new Webp(4096, 4096).image(0, 0, 1, 1, BLENDED, 50, solid(4096, 4096, RED));
        for (int i = 0; i < 2; i++) {
            webp.frame(0, 0, 4096, 4096, BLENDED, 50, GREEN);
        }

        assertRejected("Malformed WebP VP8L chunk", webp.bytes());
    }

    @Test
    void largeAnimatedWebpCanvasIsRejected() {
        assertRejected("Image is 4097x1", new Webp(4097, 1).frame(0, 0, 1, 1, BLENDED, 50, RED).bytes());
        assertRejected("Image is 16777216x16777216", new Webp(1 << 24, 1 << 24).frame(0, 0, 1, 1, BLENDED, 50, RED).bytes());
    }

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void manyCodeGroupsInEveryFrameDecodeInTime() throws IOException {
        String codeGroup = "1 0 0 0  ".repeat(5);
        byte[] image = chunk(losslessHeader("0 0 1 000  0  1 0 1 11100100  1 0 1 01010000  1 0 0 0  1 0 0 0  1 0 0 0"
                + codeGroup.repeat(ChatWebp.MAX_CODE_GROUPS)), "VP8L");
        Webp webp = new Webp(1, 1);
        for (int i = 0; i < ChatImage.MAX_FRAMES; i++) {
            webp.image(0, 0, 1, 1, BLENDED, 50, image);
        }

        assertEquals(ChatImage.MAX_FRAMES, ChatImage.decode(webp.bytes()).frames().size());
    }

    @Test
    void webpHoldsOneImage() {
        byte[] image = Arrays.copyOfRange(WEBP_LOSSY_ALPHA, indexOf(WEBP_LOSSY_ALPHA, "VP8 "), WEBP_LOSSY_ALPHA.length);
        assertRejected("Malformed WebP VP8  chunk", withChunk(WEBP_LOSSY_ALPHA, image));

        int alpha = indexOf(WEBP_LOSSY_ALPHA, "ALPH");
        assertRejected("Malformed WebP ALPH chunk", withChunk(WEBP_LOSSY_ALPHA, Arrays.copyOfRange(WEBP_LOSSY_ALPHA, alpha, alpha + 18)));
    }

    @Test
    void webpColorProfileMustFitItsChunk() {
        byte[] profile = ByteBuffer.allocate(8 + 128).put("ICCP".getBytes(StandardCharsets.ISO_8859_1))
                .putInt(Integer.reverseBytes(128)).putInt(Integer.MAX_VALUE).array();

        assertRejected("Malformed WebP ICCP chunk", withChunk(WEBP_LOSSY_ALPHA, profile));
    }

    @Test
    void webpChunkMustFitTheFile() {
        byte[] image = WEBP_LOSSY_ALPHA.clone();
        ByteBuffer.wrap(image).putInt(indexOf(image, "ALPH") + 4, 0xFFFFFFFF);

        assertRejected("Malformed WebP ALPH chunk", image);
    }

    @Test
    void largeWebpCanvasIsRejected() {
        byte[] image = WEBP_LOSSY.clone();
        ByteBuffer.wrap(image).putInt(indexOf(image, "VP8 ") + 14, 0xFF3FFF3F);

        assertRejected("Image is 16383x16383", image);
    }

    @Test
    void gifDrawsFramesAtTheirOffsets() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(4, 3)
                .frame(0, 0, 4, 3, KEEP, 10, 1)
                .frame(1, 1, 2, 1, KEEP, 10, 2, 0)
                .frame(3, 2, 4, 4, KEEP, 10, 3)
                .bytes());

        assertSize(4, 3, image);
        assertEquals(3, image.frames().size());
        assertRow(image, 0, 1, RED, RED, RED, RED);
        assertRow(image, 1, 0, RED, RED, RED, RED);
        assertRow(image, 1, 1, RED, GREEN, RED, RED);
        assertRow(image, 2, 1, RED, GREEN, RED, RED);
        assertRow(image, 2, 2, RED, RED, RED, BLUE);
    }

    @Test
    void gifRestoresTheBackgroundOfOneFrameOnly() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(3, 1)
                .frame(0, 0, 3, 1, KEEP, 10, 1)
                .frame(1, 0, 1, 1, TO_BACKGROUND, 10, 2)
                .frame(2, 0, 1, 1, KEEP, 10, 3)
                .bytes());

        assertRow(image, 1, 0, RED, GREEN, RED);
        assertRow(image, 2, 0, RED, CLEAR, BLUE);
    }

    @Test
    void gifRestoresWhatWasThereBefore() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(3, 1)
                .frame(0, 0, 3, 1, KEEP, 10, 1)
                .frame(0, 0, 2, 1, TO_PREVIOUS, 10, 2)
                .frame(1, 0, 1, 1, TO_PREVIOUS, 10, 3)
                .frame(2, 0, 1, 1, KEEP, 10, 0)
                .bytes());

        assertRow(image, 1, 0, GREEN, GREEN, RED);
        assertRow(image, 2, 0, RED, BLUE, RED);
        assertRow(image, 3, 0, RED, RED, RED);
    }

    @Test
    void encodedGifComposesOffsetsAndEveryDisposal() throws IOException {
        ChatImage.Animation image = ChatImage.decode(GIF_ANIMATED);

        assertSize(8, 6, image);
        assertEquals(5, image.frames().size());
        assertFrame(image, 0, "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR");
        assertFrame(image, 1, "RRRRRRRR", "RGGRRRRR", "RGGRRRRR", "RRRRRRRR", "RRRRRRRR", "RRRRRRRR");
        assertFrame(image, 2, "RRRRRRRR", "RGGRRRRR", "RGGBBRRR", "RRRBBRRR", "RRRRRRRR", "RRRRRRRR");
        assertFrame(image, 3, "RRRRRRRR", "RGGRRRRR", "RGG..RRR", "RRR..RRR", "RRRRRRRR", "RRRRRGGG");
        assertFrame(image, 4, "BRRRRRRR", "RGGRRRRR", "RGG..RRR", "RRR..RRR", "RRRRRRRR", "RRRRRRRR");
    }

    @Test
    void encodedGifShowsOtherPixelsOnEveryFrameChange() throws IOException {
        ChatImage.Animation image = ChatImage.decode(GIF_ANIMATED);

        int[] starts = {0, 50, 150, 270, 300, 400};
        for (int i = 1; i < starts.length; i++) {
            int before = image.timing().currentFrameIndex(starts[i] - 1);
            int after = image.timing().currentFrameIndex(starts[i]);
            assertEquals(i - 1, before);
            assertEquals(i % 5, after);
            assertFalse(Arrays.equals(pixels(image, before), pixels(image, after)), "Frames " + before + " and " + after);
        }
    }

    @Test
    void gifStartsTransparent() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(3, 1)
                .frame(1, 0, 1, 1, TO_PREVIOUS, 10, 1)
                .frame(2, 0, 1, 1, KEEP, 10, 2)
                .bytes());

        assertRow(image, 0, 0, CLEAR, RED, CLEAR);
        assertRow(image, 1, 0, CLEAR, CLEAR, GREEN);
    }

    @Test
    void gifWithoutControlBlocksOrTrailer() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(2, 1).plainFrame(0, 0, 2, 1, 1).plainFrame(0, 0, 1, 1, 2).withoutTrailer());

        assertRow(image, 0, 0, RED, RED);
        assertRow(image, 1, 0, GREEN, RED);
        assertEquals(0, image.frameAt(99));
        assertEquals(1, image.frameAt(100));
    }

    @Test
    void gifGrowsAnEmptyScreenToItsFirstFrame() throws IOException {
        assertSize(3, 3, ChatImage.decode(new Gif(0, 0).frame(1, 1, 2, 2, KEEP, 10, 1).bytes()));
    }

    @Test
    void everyFrameIsArgbOfTheSameSize() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Gif(5, 4)
                .frame(0, 0, 5, 4, KEEP, 10, 1)
                .frame(1, 1, 1, 1, TO_BACKGROUND, 10, 2)
                .frame(2, 2, 1, 1, TO_PREVIOUS, 10, 3)
                .bytes());

        for (BufferedImage frame : image.frames()) {
            assertEquals(5, frame.getWidth());
            assertEquals(4, frame.getHeight());
            assertEquals(BufferedImage.TYPE_INT_ARGB, frame.getType());
        }
        assertThrows(UnsupportedOperationException.class, () -> image.frames().clear());
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "49, 0", "50, 1", "169, 1", "170, 2", "199, 2", "200, 0", "250, 1", "-1, 2", "-31, 1", "-200, 0",
            "2000000000050, 1", "9223372036854775807, 0", "-9223372036854775808, 2"})
    void framesLastAsLongAsTheyDeclare(long elapsed, int frame) throws IOException {
        ChatImage.Animation image = timed(5, 12, 3);

        assertEquals(frame, image.timing().currentFrameIndex(elapsed));
        assertEquals(frame, image.frameAt(elapsed));
        assertEquals(frame, image.timing().frameAt(elapsed));
    }

    @ParameterizedTest
    @CsvSource({"0, 100", "1, 100", "2, 20", "3, 30", "65535, 655350"})
    void veryShortDelaysAreSlowedDown(int hundredths, int millis) throws IOException {
        ChatImage.Animation image = timed(hundredths, 10);

        assertEquals(0, image.frameAt(millis - 1));
        assertEquals(1, image.frameAt(millis));
        assertEquals(1, image.frameAt(millis + 99));
        assertEquals(0, image.frameAt(millis + 100));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 99, 100, 12345, -1, Long.MIN_VALUE, Long.MAX_VALUE})
    void stillImagesHaveOneFrame(long elapsed) throws IOException {
        assertEquals(0, ChatImage.decode(encode(filled(2, 2, 0), "png")).frameAt(elapsed));
        assertEquals(0, timed(7).frameAt(elapsed));
    }

    @Test
    void sizesUpToTheLimitDecode() throws IOException {
        assertSize(ChatImage.MAX_DIMENSION, 1, ChatImage.decode(encode(filled(ChatImage.MAX_DIMENSION, 1, 0), "png")));
        assertSize(1, ChatImage.MAX_DIMENSION, ChatImage.decode(new Gif(1, ChatImage.MAX_DIMENSION).frame(0, 0, 1, 1, KEEP, 10, 1).bytes()));
    }

    @ParameterizedTest
    @CsvSource({"4097, 1", "1, 4097", "2147483647, 2147483647"})
    void largePngIsRejectedByItsHeader(int width, int height) throws IOException {
        assertRejected("Image is " + width + "x" + height, pngHeader(width, height));
    }

    @Test
    void largeJpegIsRejectedByItsHeader() throws IOException {
        byte[] image = encode(filled(8, 8, 0), "jpeg");
        int frame = IntStream.range(0, image.length).filter(i -> image[i] == (byte) 0xFF && image[i + 1] == (byte) 0xC0).findFirst().orElseThrow();
        ByteBuffer.wrap(image).putInt(frame + 5, 0x20002000);

        assertRejected("Image is 8192x8192", image);
    }

    @Test
    void largeGifIsRejected() throws IOException {
        assertRejected("Image is 4097x1", new Gif(4097, 1).frame(0, 0, 1, 1, KEEP, 10, 1).bytes());
        assertRejected("Image is 65535x65535", new Gif(1, 1).declaredFrame(65535, 65535).bytes());
        assertRejected("Image is 4097x1", new Gif(1, 1).frame(4096, 0, 1, 1, KEEP, 10, 1).bytes());
    }

    @Test
    void gifFrameCountIsLimited() throws IOException {
        Gif gif = new Gif(1, 1);
        for (int i = 0; i < ChatImage.MAX_FRAMES; i++) {
            gif.frame(0, 0, 1, 1, KEEP, 10, 1);
        }
        assertEquals(ChatImage.MAX_FRAMES, ChatImage.decode(gif.bytes()).frames().size());

        assertRejected("GIF has 513 frames", gif.frame(0, 0, 1, 1, KEEP, 10, 1).bytes());
        assertRejected("GIF has 0 frames", new Gif(1, 1).bytes());
    }

    @Test
    void gifPixelsAreLimitedOverAllFrames() throws IOException {
        Gif canvas = new Gif(4096, 4096);
        Gif parts = new Gif(1, 1).frame(0, 0, 1, 1, KEEP, 10, 1);
        for (int i = 0; i < 3; i++) {
            canvas.frame(0, 0, 1, 1, KEEP, 10, 1);
            parts.declaredFrame(4096, 4096);
        }

        assertRejected("Image decodes to 50331648 pixels", canvas.bytes());
        assertRejected("Image decodes to 50331649 pixels", parts.bytes());
    }

    @Test
    void jpegScansAreLimited() throws IOException {
        byte[] image = encode(filled(8, 8, 0), "jpeg");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(image, 0, image.length - 2);
        for (int i = 0; i < ChatImage.MAX_JPEG_SCANS; i++) {
            out.write(0xFF);
            out.write(0xDA);
        }

        assertRejected("JPEG has more than 256 scans", out.toByteArray());
    }

    @Test
    void fileSizeIsLimited() throws IOException {
        byte[] image = encode(filled(2, 2, 0), "png");

        assertSize(2, 2, ChatImage.decode(Arrays.copyOf(image, ChatUrls.MAX_BYTES)));
        assertRejected("Image is larger than", Arrays.copyOf(image, ChatUrls.MAX_BYTES + 1));
    }

    @Test
    void otherFormatsAreRejected() throws IOException {
        assertRejected("Unsupported image format", new byte[0]);
        assertRejected("Unsupported image format", "<html>not found</html>".getBytes(StandardCharsets.UTF_8));
        assertRejected("Unsupported image format", encode(filled(2, 2, 0), "tiff"));
    }

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void damagedFilesOnlyThrowIoExceptions() throws IOException {
        BufferedImage source = new BufferedImage(9, 9, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 81; i++) {
            source.setRGB(i % 9, i / 9, i * 0x030507);
        }
        List<byte[]> images = List.of(encode(source, "png"), encode(source, "jpeg"), encode(source, "gif"),
                WEBP_LOSSY, WEBP_LOSSLESS, WEBP_LOSSY_ALPHA, WEBP_ANIMATED, WEBP_ENCODED, WEBP_TRANSFORMED, WEBP_CODE_GROUPS);
        for (byte[] image : images) {
            for (int i = 0; i < image.length; i++) {
                decodeDamaged(Arrays.copyOf(image, i));
                byte[] flipped = image.clone();
                flipped[i] ^= (byte) 0xFF;
                decodeDamaged(flipped);
            }
        }
    }

    // Damage that still decodes is fine, and any other exception fails the test.
    private static void decodeDamaged(byte[] bytes) {
        try {
            ChatImage.decode(bytes);
        } catch (IOException expected) {
            // Rejected as it should be.
        }
    }

    private static void assertLaterFrameRejected(String reason, byte[] image) {
        assertRejected(reason, new Webp(2, 2).frame(0, 0, 2, 2, BLENDED, 50, RED).image(0, 0, 1, 1, BLENDED, 50, image).bytes());
    }

    private static ChatImage.Animation timed(int... hundredths) throws IOException {
        Gif gif = new Gif(1, 1);
        for (int delay : hundredths) {
            gif.frame(0, 0, 1, 1, KEEP, delay, 1);
        }
        return ChatImage.decode(gif.bytes());
    }

    private static void assertRejected(String reason, byte[] bytes) {
        String message = assertThrows(IOException.class, () -> ChatImage.decode(bytes)).getMessage();
        assertTrue(message.startsWith(reason), message);
    }

    private static void assertSize(int width, int height, ChatImage.Animation image) {
        assertEquals(width + "x" + height, image.width() + "x" + image.height());
    }

    private static void assertRow(ChatImage.Animation image, int frame, int y, int... expected) {
        String actual = hex(image.frames().get(frame).getRGB(0, y, image.width(), 1, null, 0, image.width()));
        assertEquals(hex(expected), actual);
    }

    private static void assertFrame(ChatImage.Animation image, int frame, String... rows) {
        assertEquals(rows.length, image.height());
        for (int y = 0; y < rows.length; y++) {
            assertRow(image, frame, y, rows[y].chars().map(color -> PALETTE[".RGB".indexOf(color)]).toArray());
        }
    }

    private static int[] pixels(ChatImage.Animation image, int frame) {
        return image.frames().get(frame).getRGB(0, 0, image.width(), image.height(), null, 0, image.width());
    }

    private static void assertPixels(ChatImage.Animation image, IntBinaryOperator rgb) {
        for (int y = 0; y < image.height(); y++) {
            int row = y;
            assertRow(image, 0, y, IntStream.range(0, image.width()).map(x -> 0xFF000000 | rgb.applyAsInt(x, row)).toArray());
        }
    }

    private static int noise(int x, int y) {
        int seed = x * 374761393 + y * 668265263;
        return (seed ^ seed >>> 13) * 1274126177 >>> 16;
    }

    private static String hex(int[] colors) {
        return Arrays.stream(colors).mapToObj(Integer::toHexString).toList().toString();
    }

    private static void assertColor(int expected, int actual) {
        for (int shift = 0; shift < 32; shift += 8) {
            assertEquals(expected >>> shift & 0xFF, actual >>> shift & 0xFF, 4, Integer.toHexString(actual));
        }
    }

    private static BufferedImage filled(int width, int height, int rgb) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    private static byte[] pngHeader(int width, int height) throws IOException {
        byte[] header = ByteBuffer.allocate(17).put("IHDR".getBytes(StandardCharsets.ISO_8859_1))
                .putInt(width).putInt(height).put(new byte[]{8, 6, 0, 0, 0}).array();
        CRC32 crc = new CRC32();
        crc.update(header);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(out);
        data.writeLong(0x89504E470D0A1A0AL);
        data.writeInt(13);
        data.write(header);
        data.writeInt((int) crc.getValue());
        data.writeInt(0);
        data.write("IDAT".getBytes(StandardCharsets.ISO_8859_1));
        data.writeInt(0x35AF061E);
        return out.toByteArray();
    }

    private static byte[] base64(String text) {
        return Base64.getDecoder().decode(text);
    }

    private static int indexOf(byte[] bytes, String chunk) {
        int at = new String(bytes, StandardCharsets.ISO_8859_1).indexOf(chunk);
        assertTrue(at > 0, chunk);
        return at;
    }

    // A group map of one pixel, whose green and red hold the highest group.
    private static byte[] codeGroupsHeader(String green, String red) {
        return losslessHeader("0 0 1 000  0  1 0 1 " + green + "  1 0 1 " + red + "  1 0 0 0  1 0 0 0  1 0 0 0");
    }

    /** A WebP of one pixel that ends after the given bits, which are written in the order of the stream. */
    private static byte[] losslessHeader(String spacedBits) {
        String bits = spacedBits.replace(" ", "");
        BitSet stream = new BitSet();
        IntStream.range(0, bits.length()).filter(i -> bits.charAt(i) == '1').forEach(stream::set);
        int length = 5 + (bits.length() + 7) / 8;
        return ByteBuffer.allocate(20 + length).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".getBytes(StandardCharsets.ISO_8859_1)).putInt(12 + length)
                .put("WEBPVP8L".getBytes(StandardCharsets.ISO_8859_1)).putInt(length)
                .put((byte) 0x2F).putInt(0).put(stream.toByteArray()).array();
    }

    /** A lossless image chunk of one color, whose pixels take no bits. */
    private static byte[] solid(int width, int height, int argb) {
        StringBuilder codes = new StringBuilder("0 0 0");
        for (int shift : new int[]{8, 16, 0, 24}) {
            codes.append("1 0 1");
            IntStream.range(shift, shift + 8).forEach(bit -> codes.append(argb >>> bit & 1));
        }
        byte[] image = chunk(losslessHeader(codes + "1 0 0 0"), "VP8L");
        ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN).putInt(9, width - 1 | height - 1 << 14);
        return image;
    }

    /** The chunk of this type in a file, with its header and padding. */
    private static byte[] chunk(byte[] webp, String type) {
        int at = indexOf(webp, type);
        int length = ByteBuffer.wrap(webp).order(ByteOrder.LITTLE_ENDIAN).getInt(at + 4);
        return chunk(type, Arrays.copyOfRange(webp, at + 8, at + 8 + length));
    }

    private static byte[] chunk(String type, byte[] body) {
        return ByteBuffer.allocate(8 + body.length + body.length % 2).order(ByteOrder.LITTLE_ENDIAN)
                .put(type.getBytes(StandardCharsets.ISO_8859_1)).putInt(body.length).put(body).array();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    private static byte[] withChunk(byte[] webp, byte[] chunk) {
        byte[] joined = Arrays.copyOf(webp, webp.length + chunk.length);
        System.arraycopy(chunk, 0, joined, webp.length, chunk.length);
        return ByteBuffer.wrap(joined).putInt(4, Integer.reverseBytes(joined.length - 8)).array();
    }

    /** Writes animated WebPs with a white background, also ones that no encoder would write. */
    private static final class Webp {
        private final ByteArrayOutputStream chunks = new ByteArrayOutputStream();

        Webp(int width, int height) {
            ByteBuffer header = ByteBuffer.allocate(10).put((byte) 0x12);
            putThreeBytes(header.position(4), width - 1, height - 1);
            chunks.writeBytes(chunk("VP8X", header.array()));
            chunks.writeBytes(chunk("ANIM", new byte[]{-1, -1, -1, -1, 0, 0}));
        }

        Webp frame(int x, int y, int width, int height, int flags, int millis, int argb) {
            return image(x, y, width, height, flags, millis, solid(width, height, argb));
        }

        Webp image(int x, int y, int width, int height, int flags, int millis, byte[] image) {
            ByteBuffer frame = ByteBuffer.allocate(16 + image.length);
            putThreeBytes(frame, x / 2, y / 2, width - 1, height - 1, millis);
            chunks.writeBytes(chunk("ANMF", frame.put((byte) flags).put(image).array()));
            return this;
        }

        byte[] bytes() {
            byte[] body = chunks.toByteArray();
            return ByteBuffer.allocate(12 + body.length).order(ByteOrder.LITTLE_ENDIAN)
                    .put("RIFF".getBytes(StandardCharsets.ISO_8859_1)).putInt(4 + body.length)
                    .put("WEBP".getBytes(StandardCharsets.ISO_8859_1)).put(body).array();
        }

        private static void putThreeBytes(ByteBuffer target, int... values) {
            for (int value : values) {
                target.put((byte) value).put((byte) (value >> 8)).put((byte) (value >> 16));
            }
        }
    }

    /** Writes GIFs byte by byte, because ImageIO cannot write the malformed ones. */
    private static final class Gif {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Gif(int width, int height) {
            out.writeBytes("GIF89a".getBytes(StandardCharsets.ISO_8859_1));
            shorts(width, height);
            out.writeBytes(new byte[]{(byte) 0x91, 0, 0});
            for (int color : PALETTE) {
                out.write(color >> 16);
                out.write(color >> 8);
                out.write(color);
            }
        }

        /** Colors are palette indexes; the last one fills the rest and index 0 is transparent. */
        Gif frame(int x, int y, int width, int height, int disposal, int hundredths, int... colors) {
            out.writeBytes(new byte[]{0x21, (byte) 0xF9, 4, (byte) (disposal << 2 | 1)});
            shorts(hundredths);
            out.write(0);
            out.write(0);
            return plainFrame(x, y, width, height, colors);
        }

        Gif plainFrame(int x, int y, int width, int height, int... colors) {
            out.write(0x2C);
            shorts(x, y, width, height);
            out.write(0);
            pixels(IntStream.range(0, width * height).map(i -> colors[Math.min(i, colors.length - 1)]).toArray());
            return this;
        }

        Gif declaredFrame(int width, int height) {
            out.write(0x2C);
            shorts(0, 0, width, height);
            out.write(0);
            pixels(1);
            return this;
        }

        byte[] bytes() {
            byte[] frames = out.toByteArray();
            byte[] complete = Arrays.copyOf(frames, frames.length + 1);
            complete[frames.length] = 0x3B;
            return complete;
        }

        byte[] withoutTrailer() {
            return out.toByteArray();
        }

        private void shorts(int... values) {
            for (int value : values) {
                out.write(value);
                out.write(value >> 8);
            }
        }

        // Clears the code table every other pixel, which keeps all codes at three bits.
        private void pixels(int... indexes) {
            IntStream.Builder codes = IntStream.builder();
            for (int i = 0; i < indexes.length; i++) {
                if (i % 2 == 0) {
                    codes.add(4);
                }
                codes.add(indexes[i]);
            }
            int[] all = codes.add(5).build().toArray();
            byte[] data = new byte[(all.length * 3 + 7) / 8];
            for (int bit = 0; bit < all.length * 3; bit++) {
                data[bit / 8] |= (byte) ((all[bit / 3] >> bit % 3 & 1) << bit % 8);
            }
            out.write(2);
            for (int at = 0; at < data.length; at += 255) {
                int length = Math.min(255, data.length - at);
                out.write(length);
                out.write(data, at, length);
            }
            out.write(0);
        }
    }
}
