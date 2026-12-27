package com.senne.betterui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ChatBmpTest {
    // The last one is transparent, the others are the palette of the files with one.
    private static final int[] COLORS = {0xFF000000, 0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0};
    private static final String LETTERS = "KRGB.";

    private static final int HEADERS = 54;
    private static final int PIXEL_OFFSET = 10;
    private static final int HEADER_SIZE = 14;
    private static final int WIDTH = 18;
    private static final int HEIGHT = 22;
    private static final int BITS = 28;
    private static final int COMPRESSION = 30;
    private static final int COLORS_USED = 46;

    private static final int UNCOMPRESSED = 0;
    private static final int RLE8 = 1;
    private static final int EMBEDDED_PNG = 5;

    // Written by ImageMagick; all but the transparent one show the same picture.
    private static final String[] PICTURE = {"RGBRG", "BBBBB", "GRRRB"};
    private static final byte[] SIXTEEN_COLORS = base64("Qk2CAAAAAAAAAHYAAAAoAAAABQAAAAMAAAABAAQAAAAAAAwAAAAAAAAAAAAAABAAAAAQAAAAAAD/AAD/AAD/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABAAIAAiIiAAASAQAA==");
    private static final byte[] SIXTEEN_BITS = base64("Qk2uAAAAAAAAAIoAAAB8AAAABQAAAAMAAAABABAAAwAAACQAAAAAAAAAAAAAAAAAAAAAAAAAAPgAAOAHAAAfAAAAAAAAAEJHUnOPwvUoUbgeFR6F6wEzMzMTZmZmJmZmZgaZmZkJPQrXAyhcjzIAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAA4AcA+AD4APgfAAAAHwAfAB8AHwAfAAAAAPjgBx8AAPjgBwAA");
    private static final byte[] OLD_HEADER = base64("Qk1KAAAAAAAAABoAAAAMAAAABQADAAEAGAAA/wAAAP8AAP8AAP//AAAA/wAA/wAA/wAA/wAA/wAAAAAA/wD/AP8AAAAA/wD/AAA=");
    private static final byte[] TRANSPARENT = base64("Qk3GAAAAAAAAAIoAAAB8AAAABQAAAAMAAAABACAAAwAAADwAAAAAAAAAAAAAAAAAAAAAAAAAAAD/AAD/AAD/AAAAAAAA/0JHUnOPwvUoUbgeFR6F6wEzMzMTZmZmJmZmZgaZmZkJPQrXAyhcjzIAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAA/wAA/wD/AP8AAAAAAAD//wAA//8AAAAAAAAAAAAAAAAAAAAAAAAAAAAA//8AAAAAAP8A//8AAP8AAAAA");

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void rowsArePaddedAtEveryWidth(int width) throws IOException {
        BufferedImage source = new BufferedImage(width, 3, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < width * 3; i++) {
            source.setRGB(i % width, i / width, i * 0x1F3B57);
        }

        ChatImage.Animation image = ChatImage.decode(encode(source));

        assertEquals(1, image.frames().size());
        assertEquals(0, image.frameAt(12345));
        assertEquals(BufferedImage.TYPE_INT_ARGB, image.frames().getFirst().getType());
        assertArrayEquals(source.getRGB(0, 0, width, 3, null, 0, width), pixels(image));
    }

    @Test
    void encodedPalettesAndMasks() throws IOException {
        assertPicture(SIXTEEN_COLORS, PICTURE);
        assertPicture(SIXTEEN_BITS, PICTURE);
    }

    @Test
    void alphaMaskKeepsTransparency() throws IOException {
        assertPicture(TRANSPARENT, "R.GB.", ".....", "BG.RR");
    }

    // Many programs declare an alpha mask and then leave every alpha byte empty.
    @Test
    void emptyAlphaIsShownOpaque() throws IOException {
        byte[] image = TRANSPARENT.clone();
        for (int alpha = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN).getInt(PIXEL_OFFSET) + 3; alpha < image.length; alpha += 4) {
            image[alpha] = 0;
        }

        assertPicture(image, "RKGBK", "KKKKK", "BGKRR");
    }

    @Test
    void twoColors() throws IOException {
        byte[] rows = {0b0000_0001, 0b0100_0000, 0, 0, (byte) 0b1010_0000, 0, 0, 0};

        assertPicture(bmp(10, 2, 1, UNCOMPRESSED, 2, rows), "RKRKKKKKKK", "KKKKKKKRKR");
    }

    @Test
    void paletteOf256Colors() throws IOException {
        assertPicture(bmp(3, 2, 8, UNCOMPRESSED, 4, new byte[]{1, 2, 3, 0, 3, 0, 1, 0}), "BKR", "RGB");
    }

    @Test
    void sixteenBitsWithoutMasksUseFiveForEachColor() throws IOException {
        byte[] row = {0, 0x7C, (byte) 0xE0, 0x03, 0x1F, 0, 0, 0};

        assertPicture(bmp(3, 1, 16, UNCOMPRESSED, 0, row), "RGB");
    }

    @Test
    void unusedByteOf32BitsIsNotAlpha() throws IOException {
        byte[] row = {0, 0, -1, 0, 0, -1, 0, 0, -1, 0, 0, 0};

        assertPicture(bmp(3, 1, 32, UNCOMPRESSED, 0, row), "RGB");
    }

    @Test
    void negativeHeightStartsAtTheTop() throws IOException {
        byte[] rows = {0, 0, -1, 0, 0, -1, 0, 0};

        assertPicture(bmp(1, 2, 24, UNCOMPRESSED, 0, rows), "G", "R");
        assertPicture(bmp(1, -2, 24, UNCOMPRESSED, 0, rows), "R", "G");
    }

    @Test
    void pixelsMayStartAfterAGap() throws IOException {
        byte[] image = bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[]{7, 7, 7, 7, 0, 0, -1, 0});
        assertPicture(patched(image, PIXEL_OFFSET, HEADERS + 4), "R");
    }

    // These are rare, so refusing them is fine, but a wrong picture is not.
    @Test
    void rareVariantsAreRightOrRefused() {
        byte[] runs = {1, 2, 3, 1, 1, 3, 0, 0, 5, 3, 0, 0, 0, 3, 1, 2, 3, 0, 1, 1, 1, 2, 0, 1};

        assertPictureOrRefused(bmp(5, 3, 8, RLE8, 4, runs), PICTURE);
        assertPictureOrRefused(OLD_HEADER, PICTURE);
    }

    @Test
    void sizesUpToTheLimitDecode() throws IOException {
        int limit = ChatImage.MAX_DIMENSION;

        assertEquals(limit, ChatImage.decode(blank(limit, 1)).width());
        assertEquals(limit, ChatImage.decode(blank(1, limit)).height());
        assertRefused(blank(limit + 1, 1));
        assertRefused(blank(1, limit + 1));
        assertRefused(patched(blank(1, limit + 1), HEIGHT, -limit - 1));
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 0", "-1, 1", "-2147483648, 1", "1, -2147483648", "2147483647, 2147483647", "65536, 65536", "1073741825, 4"})
    void impossibleSizesAreRefused(int width, int height) {
        for (int bits : new int[]{1, 8, 24, 32}) {
            assertRefused(bmp(width, height, bits, UNCOMPRESSED, bits > 8 ? 0 : 2, new byte[64]));
        }
    }

    @Test
    void declaredPixelsMustExist() {
        for (int bits : new int[]{1, 8, 24, 32}) {
            assertRefused(bmp(4096, 4096, bits, UNCOMPRESSED, bits > 8 ? 0 : 2, new byte[0]));
        }
    }

    @Test
    void cutOffHeadersAreRefused() {
        byte[] image = bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[]{0, 0, -1, 0});
        for (int length = 0; length <= HEADERS; length++) {
            assertRefused(Arrays.copyOf(image, length));
        }
        assertRefused("BMW is a car, not an image".getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(ints = {1000, 0x7FFFFFFF, 0x80000000, 0xFFFFFFFF})
    void pixelsMustStartInsideTheFile(int offset) {
        assertRefused(patched(bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[4]), PIXEL_OFFSET, offset));
        assertRefused(patched(bmp(1, 1, 8, UNCOMPRESSED, 4, new byte[4]), PIXEL_OFFSET, offset));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 11, 13, 0x7FFFFFFF, 0x80000000, 0xFFFFFFFF})
    void unknownHeaderSizesAreRefused(int size) {
        assertRefused(patched(bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[4]), HEADER_SIZE, size));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 5, 23, 33, 64, 0xFFFF})
    void unknownBitCountsAreRefused(int bits) {
        byte[] image = bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[16]);
        ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN).putShort(BITS, (short) bits);

        assertRefused(image);
    }

    @ParameterizedTest
    @ValueSource(ints = {99, 0x7FFFFFFF, 0xFFFFFFFF})
    void unknownCompressionIsRefused(int compression) {
        assertRefused(patched(bmp(1, 1, 24, UNCOMPRESSED, 0, new byte[16]), COMPRESSION, compression));
    }

    @Test
    void embeddedImageCannotPassTheLimits() {
        assertRefused(bmp(1, 1, 0, EMBEDDED_PNG, 0, pngHeader(30000, 30000)));
    }

    @ParameterizedTest
    @ValueSource(ints = {257, 0x10000000, 0x7FFFFFFF, 0xFFFFFFFF})
    void hugePalettesOnlyThrowIoExceptions(int colors) {
        decodeDamaged(patched(bmp(1, 1, 8, UNCOMPRESSED, 4, new byte[4]), COLORS_USED, colors));
    }

    @Test
    void pixelsOutsideThePaletteOnlyThrowIoExceptions() {
        decodeDamaged(bmp(4, 1, 8, UNCOMPRESSED, 2, new byte[]{0, 1, 2, -1}));
    }

    @Test
    void runsOutsideTheImageOnlyThrowIoExceptions() {
        for (byte[] runs : List.of(new byte[]{-1, 1, -1, 1, -1, 1, -1, 1, 0, 1}, new byte[]{0, 2, -1, -1, 5, 1, 0, 1},
                new byte[]{0, -1, 1, 2}, new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 5, 1}, new byte[]{0, 2}, new byte[0])) {
            decodeDamaged(bmp(5, 3, 8, RLE8, 4, runs));
        }
    }

    @Test
    void damagedFilesOnlyThrowIoExceptions() throws IOException {
        List<byte[]> images = List.of(encode(new BufferedImage(5, 3, BufferedImage.TYPE_INT_RGB)),
                SIXTEEN_COLORS, SIXTEEN_BITS, OLD_HEADER, TRANSPARENT, bmp(5, 1, 8, RLE8, 4, new byte[]{5, 1, 0, 1}));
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

    private static void assertRefused(byte[] bytes) {
        assertThrows(IOException.class, () -> ChatImage.decode(bytes));
    }

    private static void assertPictureOrRefused(byte[] bytes, String... rows) {
        ChatImage.Animation image;
        try {
            image = ChatImage.decode(bytes);
        } catch (IOException refused) {
            return;
        }
        assertPicture(image, rows);
    }

    private static void assertPicture(byte[] bytes, String... rows) throws IOException {
        assertPicture(ChatImage.decode(bytes), rows);
    }

    private static void assertPicture(ChatImage.Animation image, String... rows) {
        int[] expected = String.join("", rows).chars().map(color -> COLORS[LETTERS.indexOf(color)]).toArray();
        assertEquals(rows[0].length() + "x" + rows.length, image.width() + "x" + image.height());
        assertEquals(hex(expected), hex(pixels(image)));
    }

    private static int[] pixels(ChatImage.Animation image) {
        return image.frames().getFirst().getRGB(0, 0, image.width(), image.height(), null, 0, image.width());
    }

    private static String hex(int[] colors) {
        return Arrays.stream(colors).mapToObj(Integer::toHexString).toList().toString();
    }

    private static byte[] encode(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "bmp", out));
        return out.toByteArray();
    }

    private static byte[] blank(int width, int height) {
        return bmp(width, height, 24, UNCOMPRESSED, 0, new byte[(width * 3 + 3) / 4 * 4 * height]);
    }

    private static byte[] bmp(int width, int height, int bits, int compression, int paletteSize, byte[] pixels) {
        int offset = HEADERS + paletteSize * 4;
        ByteBuffer image = ByteBuffer.allocate(offset + pixels.length).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 'B').put((byte) 'M').putInt(offset + pixels.length).putInt(0).putInt(offset)
                .putInt(40).putInt(width).putInt(height).putShort((short) 1).putShort((short) bits)
                .putInt(compression).putInt(pixels.length).putInt(0).putInt(0).putInt(paletteSize).putInt(0);
        for (int i = 0; i < paletteSize; i++) {
            image.putInt(COLORS[i] & 0xFFFFFF);
        }
        return image.put(pixels).array();
    }

    private static byte[] patched(byte[] image, int offset, int value) {
        byte[] patched = image.clone();
        ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, value);
        return patched;
    }

    // Followed by an empty IDAT chunk, which is where a reader starts to allocate the image.
    private static byte[] pngHeader(int width, int height) {
        byte[] header = ByteBuffer.allocate(17).put("IHDR".getBytes(StandardCharsets.ISO_8859_1))
                .putInt(width).putInt(height).put(new byte[]{8, 6, 0, 0, 0}).array();
        CRC32 crc = new CRC32();
        crc.update(header);
        return ByteBuffer.allocate(45).putLong(0x89504E470D0A1A0AL).putInt(13).put(header).putInt((int) crc.getValue())
                .putInt(0).put("IDAT".getBytes(StandardCharsets.ISO_8859_1)).putInt(0x35AF061E).array();
    }

    private static byte[] base64(String text) {
        return Base64.getDecoder().decode(text);
    }
}
