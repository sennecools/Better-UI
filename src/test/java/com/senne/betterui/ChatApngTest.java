package com.senne.betterui;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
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
class ChatApngTest {
    private static final int RED = 0xFFFF0000;
    private static final int BLACK = 0xFF000000;
    private static final int[] PALETTE = {0, RED, 0xFF00FF00, 0xFF0000FF, 0x800000FF};
    private static final String LETTERS = ".RGBb";

    private static final int KEEP = 0;
    private static final int TO_BACKGROUND = 1;
    private static final int TO_PREVIOUS = 2;

    private static final int REPLACED = 0;
    private static final int BLENDED = 1;

    private static final int GRAY = 0;
    private static final int RGB = 2;
    private static final int INDEXED = 3;
    private static final int GRAY_ALPHA = 4;
    private static final int RGBA = 6;

    private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] END = chunk("IEND");

    // Written by Pillow: an offset frame that restores what was there, one that clears the canvas, and one drawn on the empty canvas.
    private static final byte[] ENCODED = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAQAAAADCAYAAAC09K7GAAAACGFjVEwAAAAEAAAAAHzNZtAAAAAaZmNUTAAAAAAAAAAEAAAAAwAAAAAAAAAAAAEAFAAA2suCgQAAABVJREFUeJxj/M/A8J8BCTAxoAEMAQBhawIEQpfqeQAAABpmY1RMAAAAAQAAAAIAAAABAAAAAQAAAAEAAwAZAgBTNaQSAAAAFWZkQVQAAAACeJxjZPjP8J+BgYEBAAwGAgBpIZouAAAAGmZjVEwAAAADAAAABAAAAAMAAAAAAAAAAAADAGQBAJsEsc0AAAAVZmRBVAAAAAR4nGNgwA7+/4dgLAAAYdED/SHGog4AAAAaZmNUTAAAAAUAAAAEAAAAAwAAAAAAAAAAAAEABQAAXAAAgQAAABdmZEFUAAAABnicY2Bg+P+fgXjwn+E/AGLQA/0ro9MTAAAAAElFTkSuQmCC");

    // The chunks of a sound file of two frames: a red canvas of 2x1, and a green pixel on its right.
    private static final int ANIMATION = 2;
    private static final int FIRST_CONTROL = 3;
    private static final int FIRST_DATA = 4;
    private static final int SECOND_CONTROL = 5;
    private static final int SECOND_DATA = 6;
    private static final byte[] GREEN_PIXEL = deflate(rgba("G"));
    private static final List<byte[]> TWO_FRAMES = List.of(
            SIGNATURE, header(2, 1, 8, RGBA), animation(2),
            control(0, 2, 1, 0, 0), chunk("IDAT", deflate(rgba("RR"))),
            control(1, 1, 1, 1, 0), frameData(2, GREEN_PIXEL), END);

    @Test
    void encodedApngPlaysEveryFrame() throws IOException {
        ChatImage.Animation image = ChatImage.decode(ENCODED);

        assertEquals(4, image.frames().size());
        assertFrame(image, 0, "RRRR", "RRRR", "RRRR");
        assertFrame(image, 1, "RRRR", "RGGR", "RRRR");
        assertFrame(image, 2, "....", ".BB.", "....");
        assertFrame(image, 3, "B...", "....", "...G");
        int[] starts = {0, 50, 170, 200, 400};
        for (int i = 0; i < 4; i++) {
            assertEquals(i, image.frameAt(starts[i]));
            assertEquals(i, image.frameAt(starts[i + 1] - 1));
        }
        assertEquals(0, image.frameAt(400));
        for (BufferedImage frame : image.frames()) {
            assertEquals(BufferedImage.TYPE_INT_ARGB, frame.getType());
        }
    }

    @Test
    void twoFramesDecode() throws IOException {
        assertTwoFrames(join(TWO_FRAMES));
    }

    @ParameterizedTest
    @CsvSource({KEEP + ", RGB", TO_BACKGROUND + ", R.B", TO_PREVIOUS + ", RRB"})
    void disposalChangesOnlyItsFrame(int disposal, String last) throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(3, 1)
                .frame(0, 0, KEEP, REPLACED, "RRR")
                .frame(1, 0, disposal, REPLACED, "G")
                .frame(2, 0, KEEP, REPLACED, "B").bytes());

        assertFrame(image, 0, "RRR");
        assertFrame(image, 1, "RGR");
        assertFrame(image, 2, last);
    }

    @Test
    void restoringBeforeTheFirstFrameClears() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(2, 1)
                .frame(0, 0, TO_PREVIOUS, REPLACED, "RR")
                .frame(0, 0, KEEP, BLENDED, ".G").bytes());

        assertFrame(image, 0, "RR");
        assertFrame(image, 1, ".G");
    }

    @Test
    void framesBlendOrReplace() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(3, 1)
                .frame(0, 0, KEEP, REPLACED, "RR.")
                .frame(0, 0, TO_PREVIOUS, BLENDED, ".bb")
                .frame(0, 0, KEEP, REPLACED, ".bb").bytes());

        int[] blended = pixels(image, 1);
        assertEquals(RED, blended[0]);
        assertColor(0xFF7F0080, blended[1]);
        assertColor(0x800000FF, blended[2]);
        assertFrame(image, 2, ".bb");
    }

    @Test
    void framesAreDrawnAtTheirOffsets() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(4, 3)
                .frame(0, 0, KEEP, REPLACED, "RRRR", "RRRR", "RRRR")
                .frame(1, 1, KEEP, REPLACED, "GB", "BG").bytes());

        assertFrame(image, 1, "RRRR", "RGBR", "RBGR");
    }

    @Test
    void hiddenDefaultImageIsNotPlayed() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(2, 1).hidden("RR")
                .frame(0, 0, KEEP, BLENDED, "G")
                .frame(1, 0, KEEP, BLENDED, "B").bytes());

        assertEquals(2, image.frames().size());
        assertFrame(image, 0, "G.");
        assertFrame(image, 1, "GB");
        assertEquals(1, image.frameAt(199));
        assertEquals(0, image.frameAt(200));
    }

    @Test
    void oneFrameReplacesAHiddenDefaultImage() throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(2, 1).hidden("RR").frame(0, 0, KEEP, REPLACED, "GB").bytes());

        assertEquals(1, image.frames().size());
        assertFrame(image, 0, "GB");
    }

    @ParameterizedTest
    @CsvSource({"0, 0, 100", "0, 1000, 100", "10, 1000, 100", "11, 1000, 11", "1, 0, 100", "5, 0, 50", "1, 3, 333", "1, 4, 250",
            "1, 40000, 100", "40000, 1000, 40000", "65535, 1, 65535000"})
    void delaysAreFractionsOfASecond(int numerator, int denominator, int millis) throws IOException {
        ChatImage.Animation image = ChatImage.decode(new Apng(1, 1)
                .delay(numerator, denominator).frame(0, 0, KEEP, REPLACED, "R")
                .delay(1, 10).frame(0, 0, KEEP, REPLACED, "G").bytes());

        assertEquals(0, image.frameAt(millis - 1));
        assertEquals(1, image.frameAt(millis));
        assertEquals(1, image.frameAt(millis + 99));
        assertEquals(0, image.frameAt(millis + 100));
    }

    @Test
    void framesShareThePaletteAndItsTransparency() throws IOException {
        byte[] colors = {0, 0, 0, (byte) 0xFF, 0, 0, 0, (byte) 0xFF, 0, 0, 0, (byte) 0xFF};
        ChatImage.Animation image = ChatImage.decode(join(List.of(
                SIGNATURE, header(4, 1, 2, INDEXED), animation(3), chunk("PLTE", colors), chunk("tRNS", (byte) 0),
                control(0, 4, 1, 0, 0), chunk("IDAT", deflate(0, 0b00_01_10_11)),
                control(1, 4, 1, 0, 0), frameData(2, deflate(0, 0b11_10_01_00)),
                control(3, 1, 1, 3, 0), frameData(4, deflate(0, 0b10_00_00_00)), END)));

        assertFrame(image, 0, ".RGB");
        assertFrame(image, 1, "BGR.");
        assertFrame(image, 2, "BGRG");
    }

    @Test
    void sixteenBitFrames() throws IOException {
        ChatImage.Animation image = ChatImage.decode(join(List.of(
                SIGNATURE, header(1, 1, 16, RGB), animation(2),
                control(0, 1, 1, 0, 0), chunk("IDAT", deflate(0, 0xFF, 0xFF, 0, 0, 0, 0)),
                control(1, 1, 1, 0, 0), frameData(2, deflate(0, 0, 0, 0xFF, 0xFF, 0, 0)), END)));

        assertFrame(image, 0, "R");
        assertFrame(image, 1, "G");
    }

    // Java's own conversion treats gray with alpha as linear light, which turns 0x80 into 0xBC.
    @Test
    void grayWithAlphaKeepsItsBrightness() throws IOException {
        byte[] header = header(2, 1, 8, GRAY_ALPHA);
        byte[] first = chunk("IDAT", deflate(0, 0x80, 0xFF, 0x80, 0x40));
        int[] expected = {0xFF808080, 0x40808080};

        ChatImage.Animation still = ChatImage.decode(join(List.of(SIGNATURE, header, first, END)));
        ChatImage.Animation animated = ChatImage.decode(join(List.of(
                SIGNATURE, header, animation(2),
                control(0, 2, 1, 0, 0), first,
                control(1, 2, 1, 0, 0), frameData(2, deflate(0, 0x80, 0x40, 0x80, 0xFF)), END)));

        assertEquals(1, still.frames().size());
        assertEquals(hex(expected), hex(pixels(still, 0)));
        assertEquals(2, animated.frames().size());
        assertEquals(hex(expected), hex(pixels(animated, 0)));
        assertEquals(hex(new int[]{0x40808080, 0xFF808080}), hex(pixels(animated, 1)));
    }

    @Test
    void interlacedFrames() throws IOException {
        BufferedImage first = pattern(0x1F3B57);
        BufferedImage second = pattern(0x6D2911);
        byte[] png = interlaced(first);
        assertEquals(1, png[28]);

        ChatImage.Animation image = ChatImage.decode(join(List.of(
                Arrays.copyOf(png, 33), animation(2),
                control(0, 9, 9, 0, 0), chunk("IDAT", imageData(png)),
                control(1, 9, 9, 0, 0), frameData(2, imageData(interlaced(second))), END)));

        assertArrayEquals(first.getRGB(0, 0, 9, 9, null, 0, 9), pixels(image, 0));
        assertArrayEquals(second.getRGB(0, 0, 9, 9, null, 0, 9), pixels(image, 1));
    }

    @Test
    void frameDataMayBeSplit() throws IOException {
        byte[] red = deflate(rgba("RR"));
        assertTwoFrames(join(List.of(
                SIGNATURE, header(2, 1, 8, RGBA), animation(2), control(0, 2, 1, 0, 0),
                chunk("IDAT", Arrays.copyOf(red, 3)), chunk("IDAT"), chunk("IDAT", Arrays.copyOfRange(red, 3, red.length)),
                control(1, 1, 1, 1, 0),
                frameData(2, Arrays.copyOf(GREEN_PIXEL, 1)), frameData(3), frameData(4, Arrays.copyOfRange(GREEN_PIXEL, 1, GREEN_PIXEL.length)),
                END)));
    }

    @Test
    void otherChunksBetweenFramesAreIgnored() throws IOException {
        byte[] text = chunk("tEXt", "Comment\0acTL fcTL fdAT".getBytes(StandardCharsets.ISO_8859_1));

        assertTwoFrames(with(ANIMATION, text, TWO_FRAMES.get(ANIMATION), text));
        assertTwoFrames(with(SECOND_CONTROL, text, TWO_FRAMES.get(SECOND_CONTROL)));
    }

    @Test
    void frameChunksWithoutAnAnimationAreAStillImage() throws IOException {
        ChatImage.Animation image = ChatImage.decode(with(ANIMATION));

        assertEquals(1, image.frames().size());
        assertFrame(image, 0, "RR");
    }

    @Test
    void animationMustStartBeforeTheImage() throws IOException {
        List<byte[]> chunks = new ArrayList<>(TWO_FRAMES);
        chunks.add(FIRST_DATA, chunks.remove(ANIMATION));
        assertNotAnimated(join(chunks));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3, 513, Integer.MAX_VALUE, Integer.MIN_VALUE, -1})
    void declaredFrameCountMustMatch(int frames) throws IOException {
        assertNotAnimated(with(ANIMATION, animation(frames)));
    }

    @Test
    void frameCountIsLimited() throws IOException {
        assertEquals(ChatImage.MAX_FRAMES, ChatImage.decode(redFrames(ChatImage.MAX_FRAMES)).frames().size());
        assertNotAnimated(redFrames(ChatImage.MAX_FRAMES + 1));
    }

    @Test
    void pixelsAreLimitedOverAllFrames() throws IOException {
        assertEquals(3, ChatImage.decode(smallFramesOnAWideCanvas(3)).frames().size());

        assertNotAnimated(smallFramesOnAWideCanvas(ChatImage.MAX_FRAMES), BLACK);
    }

    @Test
    void largeAnimationCanvasesShowOnlyTheFirstFrame() throws IOException {
        assertEquals(2, ChatImage.decode(smallFramesOnAWideCanvas(2, 4096, 1024)).frames().size());
        ChatImage.Animation still = ChatImage.decode(smallFramesOnAWideCanvas(2, 4096, 1025));
        assertEquals(1, still.frames().size());
        assertEquals(BLACK, still.frames().getFirst().getRGB(0, 0));
    }

    @ParameterizedTest
    @CsvSource({"4097, 1", "1, 4097", "2147483647, 2147483647"})
    void largeCanvasIsRejected(int width, int height) {
        String message = assertThrows(IOException.class, () -> ChatImage.decode(with(1, header(width, height, 8, RGBA)))).getMessage();

        assertTrue(message.startsWith("Image is " + width + "x" + height), message);
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 0, 0", "1, 0, 0, 0", "-1, 1, 0, 0", "1, -1, 0, 0", "3, 1, 0, 0", "1, 2, 0, 0", "2, 1, 1, 0", "1, 1, 2, 0",
            "1, 1, 0, 1", "1, 1, -1, 0", "1, 1, 0, -1", "1, 1, 2147483647, 0", "2147483647, 1, 2147483647, 0", "2147483647, 2147483647, 0, 0"})
    void framesMustLieInsideTheCanvas(int width, int height, int x, int y) throws IOException {
        assertNotAnimated(with(SECOND_CONTROL, control(1, width, height, x, y)));
    }

    @Test
    void firstFrameMustCoverTheDefaultImage() throws IOException {
        assertNotAnimated(with(FIRST_CONTROL, control(0, 1, 1, 0, 0)));
        assertNotAnimated(with(FIRST_CONTROL, control(0, 1, 1, 1, 0)));
    }

    @ParameterizedTest
    @CsvSource({"3, 0", "255, 0", "0, 2", "0, 255"})
    void unknownDisposalAndBlendingAreRefused(int disposal, int blending) throws IOException {
        assertNotAnimated(with(SECOND_CONTROL, control(1, 1, 1, 1, 0, 1, 10, disposal, blending)));
    }

    @ParameterizedTest
    @CsvSource({"1, 1, 2", "0, 0, 1", "0, 1, 1", "0, 1, 3", "0, 2, 3", "0, 2, 1", "-1, 0, 1"})
    void sequenceNumbersMustCountUp(int first, int second, int data) throws IOException {
        List<byte[]> chunks = new ArrayList<>(TWO_FRAMES);
        chunks.set(FIRST_CONTROL, control(first, 2, 1, 0, 0));
        chunks.set(SECOND_CONTROL, control(second, 1, 1, 1, 0));
        chunks.set(SECOND_DATA, frameData(data, GREEN_PIXEL));

        assertNotAnimated(join(chunks));
    }

    @Test
    void everyFrameNeedsItsControlAndData() throws IOException {
        assertNotAnimated(with(SECOND_CONTROL));
        assertNotAnimated(with(SECOND_DATA));
        assertNotAnimated(with(SECOND_DATA, frameData(2)));
        assertNotAnimated(with(SECOND_CONTROL, frameData(1, GREEN_PIXEL)));
    }

    @Test
    void shortChunksAreRefused() throws IOException {
        assertNotAnimated(with(ANIMATION, chunk("acTL")));
        assertNotAnimated(with(ANIMATION, chunk("acTL", new byte[]{0, 0, 0, 2})));
        assertNotAnimated(with(SECOND_CONTROL, chunk("fcTL")));
        assertNotAnimated(with(SECOND_CONTROL, chunk("fcTL", Arrays.copyOfRange(control(1, 1, 1, 1, 0), 8, 33))));
        assertNotAnimated(with(SECOND_DATA, chunk("fdAT")));
        assertNotAnimated(with(SECOND_DATA, chunk("fdAT", new byte[]{0, 0, 2})));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MAX_VALUE, Integer.MIN_VALUE, -1, -12, 1 << 20})
    void chunksMustFitTheFile(int length) throws IOException {
        for (int index : new int[]{SECOND_CONTROL, SECOND_DATA}) {
            byte[] hostile = TWO_FRAMES.get(index).clone();
            ByteBuffer.wrap(hostile).putInt(length);
            assertNotAnimated(with(index, hostile));
        }
    }

    @Test
    void frameDataMustBeCompressed() throws IOException {
        assertNotAnimated(with(SECOND_DATA, frameData(2, new byte[]{-1, -1, -1, -1, -1, -1, -1, -1})));
    }

    @Test
    void cutOffAnimationIsNotPlayed() throws IOException {
        byte[] image = join(TWO_FRAMES);
        int start = join(TWO_FRAMES.subList(0, SECOND_CONTROL)).length;
        int end = join(TWO_FRAMES.subList(0, SECOND_DATA + 1)).length - Integer.BYTES;
        for (int length = start; length < end; length++) {
            assertNotAnimated(Arrays.copyOf(image, length));
        }
    }

    @Test
    void excessFrameDataDoesNotFillTheMemory() throws IOException {
        ByteArrayOutputStream bomb = new ByteArrayOutputStream();
        try (DeflaterOutputStream compressed = new DeflaterOutputStream(bomb)) {
            byte[] mebibyte = new byte[1 << 20];
            for (int i = 0; i < 1024; i++) {
                compressed.write(mebibyte);
            }
        }
        assertTrue(bomb.size() < ChatUrls.MAX_BYTES);

        decodeDamaged(with(SECOND_DATA, frameData(2, bomb.toByteArray())));
    }

    @Test
    void damagedFilesOnlyThrowIoExceptions() throws IOException {
        for (byte[] image : List.of(ENCODED, join(TWO_FRAMES), new Apng(2, 1).hidden("RR").frame(0, 0, KEEP, BLENDED, "bG").bytes())) {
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

    private static void assertNotAnimated(byte[] bytes) throws IOException {
        assertNotAnimated(bytes, RED);
    }

    // The format allows both refusing a broken animation and showing its default image instead.
    private static void assertNotAnimated(byte[] bytes, int defaultColor) {
        ChatImage.Animation image;
        try {
            image = ChatImage.decode(bytes);
        } catch (IOException refused) {
            return;
        }
        assertEquals(1, image.frames().size());
        assertTrue(Arrays.stream(pixels(image, 0)).allMatch(color -> color == defaultColor));
    }

    private static void assertTwoFrames(byte[] bytes) throws IOException {
        ChatImage.Animation image = ChatImage.decode(bytes);

        assertEquals(2, image.frames().size());
        assertFrame(image, 0, "RR");
        assertFrame(image, 1, "RG");
    }

    private static void assertFrame(ChatImage.Animation image, int frame, String... rows) {
        assertEquals(rows.length, image.height());
        assertEquals(hex(colors(rows)), hex(pixels(image, frame)));
    }

    private static void assertColor(int expected, int actual) {
        for (int shift = 0; shift < 32; shift += 8) {
            assertEquals(expected >>> shift & 0xFF, actual >>> shift & 0xFF, 4, Integer.toHexString(actual));
        }
    }

    private static int[] pixels(ChatImage.Animation image, int frame) {
        return image.frames().get(frame).getRGB(0, 0, image.width(), image.height(), null, 0, image.width());
    }

    private static String hex(int[] colors) {
        return Arrays.stream(colors).mapToObj(Integer::toHexString).toList().toString();
    }

    private static int[] colors(String... rows) {
        return String.join("", rows).chars().map(color -> PALETTE[LETTERS.indexOf(color)]).toArray();
    }

    private static byte[] redFrames(int count) {
        Apng image = new Apng(1, 1);
        for (int i = 0; i < count; i++) {
            image.frame(0, 0, KEEP, REPLACED, "R");
        }
        return image.bytes();
    }

    // Only the first frame is large, but every shown frame takes the memory of the whole canvas.
    private static byte[] smallFramesOnAWideCanvas(int count) {
        return smallFramesOnAWideCanvas(count, 1025, 64);
    }

    private static byte[] smallFramesOnAWideCanvas(int count, int width, int height) {
        int stride = 1 + (width + 7) / 8;
        List<byte[]> chunks = new ArrayList<>(List.of(SIGNATURE, header(width, height, 1, GRAY), animation(count),
                control(0, width, height, 0, 0), chunk("IDAT", deflate(new byte[stride * height]))));
        for (int i = 1; i < count; i++) {
            chunks.add(control(i * 2 - 1, 1, 1, 0, 0));
            chunks.add(frameData(i * 2, deflate(0, 0)));
        }
        chunks.add(END);
        return join(chunks);
    }

    private static BufferedImage pattern(int step) {
        BufferedImage image = new BufferedImage(9, 9, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 81; i++) {
            image.setRGB(i % 9, i / 9, 0xFF000000 | i * step);
        }
        return image;
    }

    private static byte[] interlaced(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        ImageWriteParam options = writer.getDefaultWriteParam();
        options.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
        try (ImageOutputStream target = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(target);
            writer.write(null, new IIOImage(image, null, null), options);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static byte[] imageData(byte[] png) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer chunks = ByteBuffer.wrap(png);
        for (int at = SIGNATURE.length; at < png.length; at += 12 + chunks.getInt(at)) {
            if (chunks.getInt(at + 4) == 0x49444154) {
                out.write(png, at + 8, chunks.getInt(at));
            }
        }
        return out.toByteArray();
    }

    private static byte[] with(int index, byte[]... replacement) {
        List<byte[]> chunks = new ArrayList<>(TWO_FRAMES);
        chunks.remove(index);
        chunks.addAll(index, List.of(replacement));
        return join(chunks);
    }

    private static byte[] join(List<byte[]> parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        parts.forEach(out::writeBytes);
        return out.toByteArray();
    }

    private static byte[] header(int width, int height, int depth, int colorType) {
        return chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) depth).put((byte) colorType).array());
    }

    // It asks to play once, which the chat ignores.
    private static byte[] animation(int frames) {
        return chunk("acTL", ByteBuffer.allocate(8).putInt(frames).putInt(1).array());
    }

    private static byte[] control(int sequence, int width, int height, int x, int y) {
        return control(sequence, width, height, x, y, 1, 10, KEEP, REPLACED);
    }

    private static byte[] control(int sequence, int width, int height, int x, int y, int numerator, int denominator, int disposal, int blending) {
        return chunk("fcTL", ByteBuffer.allocate(26).putInt(sequence).putInt(width).putInt(height).putInt(x).putInt(y)
                .putShort((short) numerator).putShort((short) denominator).put((byte) disposal).put((byte) blending).array());
    }

    private static byte[] frameData(int sequence, byte... compressed) {
        return chunk("fdAT", ByteBuffer.allocate(4 + compressed.length).putInt(sequence).put(compressed).array());
    }

    private static byte[] chunk(String type, byte... body) {
        byte[] name = type.getBytes(StandardCharsets.ISO_8859_1);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(body);
        return ByteBuffer.allocate(12 + body.length).putInt(body.length).put(name).put(body).putInt((int) crc.getValue()).array();
    }

    private static byte[] rgba(String... rows) {
        ByteBuffer lines = ByteBuffer.allocate(rows.length * (1 + rows[0].length() * 4));
        for (String row : rows) {
            lines.put((byte) 0);
            for (int color : colors(row)) {
                lines.putInt(Integer.rotateLeft(color, 8));
            }
        }
        return lines.array();
    }

    private static byte[] deflate(int... values) {
        byte[] bytes = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = (byte) values[i];
        }
        return deflate(bytes);
    }

    private static byte[] deflate(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DeflaterOutputStream compressed = new DeflaterOutputStream(out)) {
            compressed.write(bytes);
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
        return out.toByteArray();
    }

    /** Writes APNGs with sound sequence numbers; the first frame is the default image unless that one is hidden. */
    private static final class Apng {
        private final int width;
        private final int height;
        private final List<byte[]> chunks = new ArrayList<>();
        private boolean hasDefault;
        private int frames;
        private int sequence;
        private int numerator = 1;
        private int denominator = 10;

        Apng(int width, int height) {
            this.width = width;
            this.height = height;
        }

        Apng hidden(String... rows) {
            chunks.add(chunk("IDAT", deflate(rgba(rows))));
            hasDefault = true;
            return this;
        }

        Apng delay(int numerator, int denominator) {
            this.numerator = numerator;
            this.denominator = denominator;
            return this;
        }

        Apng frame(int x, int y, int disposal, int blending, String... rows) {
            chunks.add(control(sequence++, rows[0].length(), rows.length, x, y, numerator, denominator, disposal, blending));
            byte[] data = deflate(rgba(rows));
            chunks.add(hasDefault ? frameData(sequence++, data) : chunk("IDAT", data));
            hasDefault = true;
            frames++;
            return this;
        }

        byte[] bytes() {
            List<byte[]> file = new ArrayList<>(List.of(SIGNATURE, header(width, height, 8, RGBA), animation(frames)));
            file.addAll(chunks);
            file.add(END);
            return join(file);
        }
    }
}
