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
    // The reader needs several times the memory of the frame it decodes, so a few huge frames cost more than many small ones.
    static final int MAX_ANIMATED_CANVAS = 4 << 20;
    // Each scan revisits the whole image, so a few megabytes of empty scans would decode for many minutes.
    static final int MAX_JPEG_SCANS = 256;

    private static final byte[] GIF = {'G', 'I', 'F', '8'};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] BMP = {'B', 'M'};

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
            return animatedGif(builtIn("gif"), bytes, input);
        }
        if (startsWith(bytes, PNG)) {
            return ChatApng.animated(bytes) ? animatedPng(bytes) : still(read(builtIn("png"), input));
        }
        if (startsWith(bytes, JPEG)) {
            checkJpeg(bytes);
            return still(read(builtIn("jpeg"), input));
        }
        if (startsWith(bytes, BMP)) {
            return still(ChatBmp.decode(bytes));
        }
        // ImageIO only discovers plugins through the thread's class loader, which on a worker is not the mod's.
        ImageReaderSpi webp = new WebPImageReaderSpi();
        if (startsWith(bytes, RIFF) && webp.canDecodeInput(input)) {
            if (ChatWebp.animated(bytes)) {
                return animatedWebp(webp, bytes);
            }
            ChatWebp.check(bytes);
            return still(webp(webp, bytes));
        }
        throw new IOException("Unsupported image format");
    }

    private static boolean startsWith(byte[] bytes, byte[] magic) {
        return bytes.length >= magic.length && Arrays.equals(bytes, 0, magic.length, magic, 0, magic.length);
    }

    private static ImageReader builtIn(String format) {
        return ImageIO.getImageReadersByFormatName(format).next();
    }

    private static Animation still(BufferedImage image) {
        return new Animation(List.of(image), new int[]{Part.DEFAULT_MILLIS});
    }

    private static BufferedImage read(ImageReader reader, ImageInputStream input) throws IOException {
        try {
            reader.setInput(input, true, true);
            checkSize(reader.getWidth(0), reader.getHeight(0));
            return argb(reader.read(0));
        } finally {
            reader.dispose();
        }
    }

    // APNG and WebP frames lie inside the canvas, so this bounds the individual frame buffers, too.
    private static boolean firstFrameOnly(int width, int height, int count) {
        long canvas = (long) width * height;
        return count > MAX_FRAMES || canvas > MAX_ANIMATED_CANVAS || canvas * count > MAX_PIXELS;
    }

    private static Animation animatedPng(byte[] bytes) throws IOException {
        ChatApng png = new ChatApng(bytes, MAX_FRAMES + 1);
        List<ChatApng.Frame> all = png.frames();
        boolean tooLarge = firstFrameOnly(png.width(), png.height(), all.size());
        List<ChatApng.Frame> frames = tooLarge ? all.subList(0, 1) : all;
        return compose(frames.stream().map(ChatApng.Frame::part).toList(), i -> png(png.still(frames.get(i))), png.width(), png.height());
    }

    private static BufferedImage png(byte[] file) throws IOException {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            return read(builtIn("png"), input);
        }
    }

    private static BufferedImage webp(ImageReaderSpi spi, byte[] checked) throws IOException {
        try (ImageInputStream input = new WebpInput(checked)) {
            BufferedImage image = read(spi.createReaderInstance(), input);
            ChatWebp.applyRawAlpha(checked, image);
            return image;
        }
    }

    private static Animation animatedWebp(ImageReaderSpi spi, byte[] bytes) throws IOException {
        int width = ChatWebp.canvasWidth(bytes);
        int height = ChatWebp.canvasHeight(bytes);
        checkSize(width, height);
        List<ChatWebp.Frame> frames = ChatWebp.frames(bytes, MAX_FRAMES + 1);
        if (frames.isEmpty()) {
            throw new IOException("WebP has no frames");
        }
        if (firstFrameOnly(width, height, frames.size())) {
            frames = frames.subList(0, 1);
        }
        List<byte[]> files = new ArrayList<>(frames.size());
        for (ChatWebp.Frame frame : frames) {
            byte[] file = ChatWebp.still(bytes, frame);
            ChatWebp.check(file);
            files.add(file);
        }
        return compose(frames.stream().map(ChatWebp.Frame::part).toList(), i -> webp(spi, files.get(i)), width, height);
    }

    private static Animation animatedGif(ImageReader reader, byte[] bytes, ImageInputStream input) throws IOException {
        try {
            reader.setInput(input);
            int count = reader.getNumImages(true);
            if (count < 1 || count > MAX_FRAMES) {
                throw new IOException("GIF has " + count + " frames, allowed are 1 to " + MAX_FRAMES);
            }
            List<Part> parts = new ArrayList<>(count);
            long partPixels = 0;
            for (int i = 0; i < count; i++) {
                Part part = Part.ofGif(reader, i);
                checkSize(part.width, part.height);
                partPixels += (long) part.width * part.height;
                parts.add(part);
            }
            // Some encoders write a logical screen that is empty or smaller than the first frame.
            ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            Part first = parts.getFirst();
            int width = Math.max(Short.toUnsignedInt(header.getShort(6)), first.x + first.width);
            int height = Math.max(Short.toUnsignedInt(header.getShort(8)), first.y + first.height);
            checkSize(width, height);
            checkPixels((long) width * height * count);
            // Frames may overlap or lie off screen, so a small canvas does not bound the work.
            checkPixels(partPixels);
            return compose(parts, reader::read, width, height);
        } finally {
            reader.dispose();
        }
    }

    private static Animation compose(List<Part> parts, PartImages images, int width, int height) throws IOException {
        List<BufferedImage> frames = new ArrayList<>(parts.size());
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            BufferedImage shown = copy(canvas);
            Graphics2D g = shown.createGraphics();
            g.setComposite(part.blended ? AlphaComposite.SrcOver : AlphaComposite.Src);
            g.drawImage(images.read(i), part.x, part.y, null);
            g.dispose();
            frames.add(shown);
            canvas = switch (part.disposal) {
                case KEEP -> shown;
                case CLEAR -> without(shown, part);
                case RESTORE -> canvas;
            };
        }
        return new Animation(frames, parts.stream().mapToInt(Part::millis).toArray());
    }

    // Browsers clear to transparent instead of the background color that the formats describe.
    private static BufferedImage without(BufferedImage shown, Part part) {
        BufferedImage cleared = copy(shown);
        Graphics2D g = cleared.createGraphics();
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(part.x, part.y, part.width, part.height);
        g.dispose();
        return cleared;
    }

    private static BufferedImage argb(BufferedImage image) {
        if (image.getType() == BufferedImage.TYPE_INT_ARGB) {
            return image;
        }
        return image.getRaster().getNumBands() == 2 ? grayWithAlpha(image) : copy(image);
    }

    // Java2D takes these samples for linear light and would draw them too bright.
    private static BufferedImage grayWithAlpha(BufferedImage image) {
        int width = image.getWidth();
        int extraBits = image.getSampleModel().getSampleSize(0) - 8;
        BufferedImage argb = new BufferedImage(width, image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        int[] samples = new int[2 * width];
        int[] colors = new int[width];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRaster().getPixels(0, y, width, 1, samples);
            for (int x = 0; x < width; x++) {
                colors[x] = samples[2 * x + 1] >> extraBits << 24 | (samples[2 * x] >> extraBits) * 0x010101;
            }
            argb.getRaster().setDataElements(0, y, width, 1, colors);
        }
        return argb;
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    static void checkSize(int width, int height) throws IOException {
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

    private interface PartImages {
        BufferedImage read(int index) throws IOException;
    }

    /** What happens to the pixels of a frame before the next one is drawn. */
    enum Disposal {
        KEEP, CLEAR, RESTORE
    }

    /** How one frame of an animation is drawn on the canvas; without blending it also replaces what it leaves transparent. */
    record Part(int x, int y, int width, int height, boolean blended, Disposal disposal, int millis) {
        private static final int DEFAULT_MILLIS = 100;
        private static final int TOO_SHORT_MILLIS = 10;

        private static Part ofGif(ImageReader reader, int index) throws IOException {
            IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(index).getAsTree("javax_imageio_gif_image_1.0");
            IIOMetadataNode bounds = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
            IIOMetadataNode control = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
            return new Part(
                    number(bounds, "imageLeftPosition"), number(bounds, "imageTopPosition"),
                    number(bounds, "imageWidth"), number(bounds, "imageHeight"),
                    true,
                    control == null ? Disposal.KEEP : disposal(control.getAttribute("disposalMethod")),
                    control == null ? DEFAULT_MILLIS : shownMillis(number(control, "delayTime") * 10));
        }

        private static int number(IIOMetadataNode node, String attribute) {
            return Integer.parseInt(node.getAttribute(attribute));
        }

        private static Disposal disposal(String gifMethod) {
            return switch (gifMethod) {
                case "restoreToPrevious" -> Disposal.RESTORE;
                case "restoreToBackgroundColor" -> Disposal.CLEAR;
                default -> Disposal.KEEP;
            };
        }

        // Browsers slow down delays up to 10 ms, and many GIFs rely on it by declaring none.
        static int shownMillis(int declared) {
            return declared <= TOO_SHORT_MILLIS ? DEFAULT_MILLIS : declared;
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
