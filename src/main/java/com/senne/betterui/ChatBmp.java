package com.senne.betterui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Set;

/** Decodes uncompressed BMP files; the JDK's reader also opens the pictures and color profiles that a file can embed. */
final class ChatBmp {
    private static final int FILE_HEADER = 14;
    private static final int CORE_HEADER = 12;
    // The first header with a mask for transparency.
    private static final int ALPHA_HEADER = 56;
    private static final Set<Integer> HEADERS = Set.of(CORE_HEADER, 40, 52, ALPHA_HEADER, 108, 124);
    private static final int UNCOMPRESSED = 0;
    private static final int MASKS = 3;
    private static final int MASKS_WITH_ALPHA = 6;
    private static final int OPAQUE = 0xFF000000;

    private final byte[] bytes;
    private final ByteBuffer data;
    private final int header;
    private final int width;
    private final int height;
    private final boolean topDown;
    private final int depth;
    private final int compression;
    private final int stride;
    private final int start;

    private ChatBmp(byte[] bytes) throws IOException {
        this.bytes = bytes;
        data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        header = data.getInt(14);
        if (!HEADERS.contains(header)) {
            throw new IOException("Unsupported BMP header of " + Integer.toUnsignedString(header) + " bytes");
        }
        boolean core = header == CORE_HEADER;
        width = core ? Short.toUnsignedInt(data.getShort(18)) : data.getInt(18);
        int declaredHeight = core ? Short.toUnsignedInt(data.getShort(20)) : data.getInt(22);
        topDown = declaredHeight < 0;
        height = Math.abs(declaredHeight);
        ChatImage.checkSize(width, height);
        depth = Short.toUnsignedInt(data.getShort(core ? 24 : 28));
        compression = core ? UNCOMPRESSED : data.getInt(30);
        boolean supported = switch (depth) {
            case 1, 4, 8, 24 -> compression == UNCOMPRESSED;
            case 16, 32 -> compression == UNCOMPRESSED || compression == MASKS || compression == MASKS_WITH_ALPHA;
            default -> false;
        };
        if (!supported) {
            throw new IOException("Unsupported BMP with " + depth + " bits and compression " + Integer.toUnsignedString(compression));
        }
        // Each row is padded to four bytes.
        stride = (width * depth + 31) / 32 * 4;
        long declaredStart = Integer.toUnsignedLong(data.getInt(10));
        if (declaredStart < FILE_HEADER + header) {
            throw new IOException("BMP image starts inside its header");
        }
        if (declaredStart + (long) stride * height > bytes.length) {
            throw new IOException("BMP is cut off");
        }
        start = (int) declaredStart;
    }

    static BufferedImage decode(byte[] bytes) throws IOException {
        ChatBmp bmp = new ChatBmp(bytes);
        Row row = switch (bmp.depth) {
            case 16, 32 -> bmp.masked();
            case 24 -> (at, x) -> bmp.color(at + 3 * x);
            default -> bmp.indexed();
        };
        BufferedImage image = new BufferedImage(bmp.width, bmp.height, BufferedImage.TYPE_INT_ARGB);
        int[] colors = new int[bmp.width];
        for (int y = 0; y < bmp.height; y++) {
            int at = bmp.start + y * bmp.stride;
            for (int x = 0; x < bmp.width; x++) {
                colors[x] = row.color(at, x);
            }
            image.getRaster().setDataElements(0, bmp.topDown ? y : bmp.height - 1 - y, bmp.width, 1, colors);
        }
        return image;
    }

    private int color(int at) {
        return OPAQUE | (bytes[at + 2] & 0xFF) << 16 | (bytes[at + 1] & 0xFF) << 8 | bytes[at] & 0xFF;
    }

    private Row indexed() {
        int[] palette = palette();
        return (at, x) -> {
            int bit = x * depth;
            return palette[bytes[at + bit / 8] >> 8 - depth - bit % 8 & palette.length - 1];
        };
    }

    // Colors that the file leaves out are black.
    private int[] palette() {
        int[] palette = new int[1 << depth];
        Arrays.fill(palette, OPAQUE);
        int first = FILE_HEADER + header;
        int entry = header == CORE_HEADER ? 3 : 4;
        int used = header == CORE_HEADER ? 0 : data.getInt(46);
        long declared = used == 0 ? palette.length : Integer.toUnsignedLong(used);
        long count = Math.min(Math.min(declared, palette.length), (start - first) / entry);
        for (int i = 0; i < count; i++) {
            palette[i] = color(first + i * entry);
        }
        return palette;
    }

    private Row masked() {
        // The masks follow the smallest header and are part of the larger ones, which is the same place.
        boolean declared = compression != UNCOMPRESSED;
        Channel red = Channel.ofMask(declared ? data.getInt(54) : depth == 16 ? 0x7C00 : 0xFF0000);
        Channel green = Channel.ofMask(declared ? data.getInt(58) : depth == 16 ? 0x3E0 : 0xFF00);
        Channel blue = Channel.ofMask(declared ? data.getInt(62) : depth == 16 ? 0x1F : 0xFF);
        Channel alpha = Channel.ofMask(header >= ALPHA_HEADER || compression == MASKS_WITH_ALPHA ? data.getInt(66) : 0);
        boolean transparent = alpha.mask != 0 && uses(alpha);
        return (at, x) -> {
            int pixel = pixel(at, x);
            return (transparent ? alpha.valueIn(pixel) << 24 : OPAQUE) | red.valueIn(pixel) << 16 | green.valueIn(pixel) << 8 | blue.valueIn(pixel);
        };
    }

    // Many programs declare transparency and then leave it zero everywhere, which browsers show as an opaque picture.
    private boolean uses(Channel alpha) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((pixel(start + y * stride, x) & alpha.mask) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private int pixel(int at, int x) {
        return depth == 16 ? Short.toUnsignedInt(data.getShort(at + 2 * x)) : data.getInt(at + 4 * x);
    }

    private interface Row {
        int color(int at, int x);
    }

    /** One color of a pixel, scaled from the bits of its mask to eight bits. */
    private record Channel(int mask, int shift, long highest) {
        static Channel ofMask(int mask) {
            int shift = Integer.numberOfTrailingZeros(mask);
            // A color without a mask is always zero, so only the division needs a value.
            return new Channel(mask, shift, mask == 0 ? 1 : Integer.toUnsignedLong(mask >>> shift));
        }

        int valueIn(int pixel) {
            long value = Integer.toUnsignedLong((pixel & mask) >>> shift);
            return (int) ((value * 255 + highest / 2) / highest);
        }
    }
}
