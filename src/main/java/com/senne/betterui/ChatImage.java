package com.senne.betterui;

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Decodes untrusted chat images, checking every size a file declares before memory is allocated for it. */
final class ChatImage {
    static final int MAX_DIMENSION = 4096;
    static final int MAX_FRAMES = 512;
    // Over all frames together, which is 128 MiB of ARGB.
    static final int MAX_PIXELS = 32 << 20;
    // Each scan revisits the whole image, so a few megabytes of empty scans would decode for many minutes.
    static final int MAX_JPEG_SCANS = 256;

    private static final byte[] GIF = {'G', 'I', 'F', '8'};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};

    private ChatImage() {
    }

    static Animation decode(byte[] bytes) throws IOException {
        if (bytes.length > ChatUrls.MAX_BYTES) {
            throw new IOException("Image is larger than " + ChatUrls.MAX_BYTES + " bytes");
        }
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            return decode(bytes, input);
        } catch (RuntimeException malformed) {
            throw new IOException("Malformed image", malformed);
        }
    }

    private static Animation decode(byte[] bytes, ImageInputStream input) throws IOException {
        if (startsWith(bytes, GIF)) {
            return animated(builtIn("gif"), bytes, input);
        }
        if (startsWith(bytes, PNG)) {
            return still(builtIn("png"), input);
        }
        if (startsWith(bytes, JPEG)) {
            checkJpeg(bytes);
            return still(builtIn("jpeg"), input);
        }
        // ImageIO only discovers plugins through the thread's class loader, which on a worker is not the mod's.
        ImageReaderSpi webp = new WebPImageReaderSpi();
        if (startsWith(bytes, RIFF) && webp.canDecodeInput(input)) {
            ChatWebp.check(bytes);
            try (ImageInputStream bounded = new WebpInput(bytes)) {
                return still(webp.createReaderInstance(), bounded);
            }
        }
        throw new IOException("Unsupported image format");
    }

    private static boolean startsWith(byte[] bytes, byte[] magic) {
        return bytes.length >= magic.length && Arrays.equals(bytes, 0, magic.length, magic, 0, magic.length);
    }

    private static ImageReader builtIn(String format) {
        return ImageIO.getImageReadersByFormatName(format).next();
    }

    private static Animation still(ImageReader reader, ImageInputStream input) throws IOException {
        try {
            reader.setInput(input, true, true);
            checkSize(reader.getWidth(0), reader.getHeight(0));
            return new Animation(List.of(argb(reader.read(0))), new int[]{GifFrame.DEFAULT_MILLIS});
        } finally {
            reader.dispose();
        }
    }

    private static Animation animated(ImageReader reader, byte[] bytes, ImageInputStream input) throws IOException {
        try {
            reader.setInput(input);
            int count = reader.getNumImages(true);
            if (count < 1 || count > MAX_FRAMES) {
                throw new IOException("GIF has " + count + " frames, allowed are 1 to " + MAX_FRAMES);
            }
            List<GifFrame> parts = new ArrayList<>(count);
            long partPixels = 0;
            for (int i = 0; i < count; i++) {
                GifFrame part = GifFrame.read(reader, i);
                checkSize(part.width, part.height);
                partPixels += (long) part.width * part.height;
                parts.add(part);
            }
            // Some encoders write a logical screen that is empty or smaller than the first frame.
            ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            GifFrame first = parts.getFirst();
            int width = Math.max(Short.toUnsignedInt(header.getShort(6)), first.x + first.width);
            int height = Math.max(Short.toUnsignedInt(header.getShort(8)), first.y + first.height);
            checkSize(width, height);
            checkPixels((long) width * height * count);
            // Frames may overlap or lie off screen, so a small canvas does not bound the work.
            checkPixels(partPixels);
            return new Animation(compose(reader, parts, width, height), parts.stream().mapToInt(GifFrame::millis).toArray());
        } finally {
            reader.dispose();
        }
    }

    private static List<BufferedImage> compose(ImageReader reader, List<GifFrame> parts, int width, int height) throws IOException {
        List<BufferedImage> frames = new ArrayList<>(parts.size());
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < parts.size(); i++) {
            GifFrame part = parts.get(i);
            BufferedImage shown = copy(canvas);
            Graphics2D g = shown.createGraphics();
            g.drawImage(reader.read(i), part.x, part.y, null);
            g.dispose();
            frames.add(shown);
            canvas = switch (part.disposal) {
                case "restoreToPrevious" -> canvas;
                case "restoreToBackgroundColor" -> without(shown, part);
                default -> shown;
            };
        }
        return frames;
    }

    // Browsers clear to transparent instead of the background color that the format describes.
    private static BufferedImage without(BufferedImage shown, GifFrame part) {
        BufferedImage cleared = copy(shown);
        Graphics2D g = cleared.createGraphics();
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(part.x, part.y, part.width, part.height);
        g.dispose();
        return cleared;
    }

    private static BufferedImage argb(BufferedImage image) {
        return image.getType() == BufferedImage.TYPE_INT_ARGB ? image : copy(image);
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    private static void checkSize(int width, int height) throws IOException {
        if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            throw new IOException("Image is " + width + "x" + height + ", allowed is up to " + MAX_DIMENSION + "x" + MAX_DIMENSION);
        }
    }

    private static void checkPixels(long pixels) throws IOException {
        if (pixels > MAX_PIXELS) {
            throw new IOException("Image decodes to " + pixels + " pixels, allowed are " + MAX_PIXELS);
        }
    }

    private static void checkJpeg(byte[] bytes) throws IOException {
        int scans = 0;
        for (int i = 0; i < bytes.length - 1; i++) {
            if (bytes[i] == (byte) 0xFF && bytes[i + 1] == (byte) 0xDA && ++scans > MAX_JPEG_SCANS) {
                throw new IOException("JPEG has more than " + MAX_JPEG_SCANS + " scans");
            }
        }
    }

    // At the end of the data the WebP reader would go on for minutes, decoding bits that do not exist.
    private static final class WebpInput extends MemoryCacheImageInputStream {
        private static final int LOOK_AHEAD = 8;

        WebpInput(byte[] bytes) {
            super(new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length + LOOK_AHEAD)));
        }

        @Override
        public int read() throws IOException {
            return present(super.read());
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            return present(super.read(target, offset, length));
        }

        private static int present(int result) throws IOException {
            if (result < 0) {
                throw new IOException("WebP is cut off");
            }
            return result;
        }
    }

    private record GifFrame(int x, int y, int width, int height, String disposal, int millis) {
        static final int DEFAULT_MILLIS = 100;

        static GifFrame read(ImageReader reader, int index) throws IOException {
            IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(index).getAsTree("javax_imageio_gif_image_1.0");
            IIOMetadataNode bounds = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
            IIOMetadataNode control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
            return new GifFrame(
                    number(bounds, "imageLeftPosition"), number(bounds, "imageTopPosition"),
                    number(bounds, "imageWidth"), number(bounds, "imageHeight"),
                    control == null ? "none" : control.getAttribute("disposalMethod"),
                    control == null ? DEFAULT_MILLIS : millis(number(control, "delayTime")));
        }

        private static int number(IIOMetadataNode node, String attribute) {
            return Integer.parseInt(node.getAttribute(attribute));
        }

        // Browsers slow down delays below 20 ms, and many GIFs rely on it by declaring none.
        private static int millis(int hundredths) {
            return hundredths < 2 ? DEFAULT_MILLIS : hundredths * 10;
        }
    }

    /** Equally sized ARGB frames that repeat forever; a still image has one. */
    static final class Animation {
        private final List<BufferedImage> frames;
        private final Timing timing;

        private Animation(List<BufferedImage> frames, int[] millis) {
            this.frames = List.copyOf(frames);
            timing = new Timing(millis);
        }

        int width() {
            return frames.getFirst().getWidth();
        }

        int height() {
            return frames.getFirst().getHeight();
        }

        List<BufferedImage> frames() {
            return frames;
        }

        /** Does not keep the frames in memory. */
        Timing timing() {
            return timing;
        }

        int frameAt(long elapsedMillis) {
            return timing.frameAt(elapsedMillis);
        }
    }

    static final class Timing {
        private final long[] ends;

        private Timing(int[] millis) {
            ends = Arrays.stream(millis).asLongStream().toArray();
            Arrays.parallelPrefix(ends, Long::sum);
        }

        /** The index of the frame to show, for any clock that counts milliseconds. */
        int currentFrameIndex(long elapsedMs) {
            long at = Math.floorMod(elapsedMs, ends[ends.length - 1]);
            int end = Arrays.binarySearch(ends, at);
            return end < 0 ? -end - 1 : end + 1;
        }

        int frameAt(long elapsedMillis) {
            return currentFrameIndex(elapsedMillis);
        }
    }
}
