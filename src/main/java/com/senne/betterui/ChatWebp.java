package com.senne.betterui;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Finds the frames of WebP files and rejects images on which the TwelveMonkeys reader would run for hours or allocate without a limit. */
final class ChatWebp {
    // The most that libwebp writes; the format allows 65536, for which the reader needs hundreds of megabytes.
    static final int MAX_CODE_GROUPS = 2600;

    private static final int FIRST_CHUNK = 12;
    private static final int EXTENDED_HEADER = 30;
    private static final int FRAME_HEADER = 16;
    private static final int ANIMATED = 2;
    private static final int TRANSPARENT = 16;
    private static final int CLEARED = 1;
    private static final int OPAQUE = 2;
    private static final int DIMENSION = 0x3FFF;
    private static final int LITERALS = 256;
    private static final int LENGTHS = 24;
    private static final int DISTANCES = 40;
    private static final int MAX_CODE_LENGTH = 15;
    private static final int[] CODE_LENGTH_ORDER = {17, 18, 0, 1, 2, 3, 4, 5, 16, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

    private final byte[] bytes;
    private final ByteBuffer data;

    private ChatWebp(byte[] bytes) {
        this.bytes = bytes;
        data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    static boolean animated(byte[] bytes) {
        return new ChatWebp(bytes).type(FIRST_CHUNK).equals("VP8X") && (bytes[20] & ANIMATED) != 0;
    }

    static int canvasWidth(byte[] bytes) {
        return new ChatWebp(bytes).uint24(24) + 1;
    }

    static int canvasHeight(byte[] bytes) {
        return new ChatWebp(bytes).uint24(27) + 1;
    }

    /** The first frames of an animation, of which the images are not checked yet. */
    static List<Frame> frames(byte[] bytes, int limit) throws IOException {
        ChatWebp webp = new ChatWebp(bytes);
        List<Frame> frames = new ArrayList<>();
        long end = webp.end();
        long next;
        for (long at = EXTENDED_HEADER; at < end && frames.size() < limit; at = next) {
            next = webp.next(at, end);
            if (webp.type((int) at).equals("ANMF")) {
                frames.add(webp.frame((int) at + 8));
            }
        }
        return frames;
    }

    /** The image of a frame as a file of its own, because the reader does not compose animations. */
    static byte[] still(byte[] bytes, Frame frame) {
        int length = frame.end - frame.start;
        ByteBuffer file = ByteBuffer.allocate(EXTENDED_HEADER + length).order(ByteOrder.LITTLE_ENDIAN);
        file.put("RIFF".getBytes(StandardCharsets.ISO_8859_1)).putInt(file.capacity() - 8);
        file.put("WEBPVP8X".getBytes(StandardCharsets.ISO_8859_1)).putInt(10).putInt(TRANSPARENT);
        // Each size takes three bytes, so the next one overwrites the fourth.
        file.putInt(24, frame.part.width() - 1).putShort(27, (short) (frame.part.height() - 1));
        return file.put(EXTENDED_HEADER, bytes, frame.start, length).array();
    }

    /** Checks a file that is not animated. */
    static void check(byte[] bytes) throws IOException {
        ChatWebp webp = new ChatWebp(bytes);
        switch (webp.type(FIRST_CHUNK)) {
            case "VP8L" -> webp.checkLossless(FIRST_CHUNK + 8);
            case "VP8X" -> webp.checkChunks(canvasWidth(bytes), canvasHeight(bytes));
            default -> {
            }
        }
    }

    /** Applies transparency that is stored without compression, which the reader leaves out. */
    static void applyRawAlpha(byte[] bytes, BufferedImage argb) throws IOException {
        ChatWebp webp = new ChatWebp(bytes);
        if (!webp.type(FIRST_CHUNK).equals("VP8X")) {
            return;
        }
        long end = webp.end();
        long next;
        for (long at = EXTENDED_HEADER; at < end; at = next) {
            next = webp.next(at, end);
            int body = (int) at + 8;
            if (webp.type((int) at).equals("ALPH") && (bytes[body] & 3) == 0) {
                webp.applyRawAlpha(body, argb);
            }
        }
    }

    private void applyRawAlpha(int body, BufferedImage argb) {
        int filter = bytes[body] >> 2 & 3;
        int width = argb.getWidth();
        int[] above = new int[width];
        for (int y = 0, at = body + 1; y < argb.getHeight(); y++) {
            int[] colors = argb.getRGB(0, y, width, 1, null, 0, width);
            int corner = 0;
            for (int x = 0; x < width; x++, at++) {
                int up = above[x];
                int left = x > 0 ? above[x - 1] : up;
                int predicted = switch (filter) {
                    case 0 -> 0;
                    case 1 -> left;
                    case 2 -> y > 0 ? up : left;
                    default -> x == 0 || y == 0 ? left : Math.clamp(left + up - corner, 0, 255);
                };
                corner = up;
                above[x] = predicted + bytes[at] & 0xFF;
                colors[x] = above[x] << 24 | colors[x] & 0xFFFFFF;
            }
            argb.setRGB(0, y, width, 1, colors, 0, width);
        }
    }

    private Frame frame(int body) throws IOException {
        int flags = bytes[body + 15];
        ChatImage.Part part = new ChatImage.Part(2 * uint24(body), 2 * uint24(body + 3), uint24(body + 6) + 1, uint24(body + 9) + 1,
                (flags & OPAQUE) == 0,
                (flags & CLEARED) == 0 ? ChatImage.Disposal.KEEP : ChatImage.Disposal.CLEAR,
                ChatImage.Part.shownMillis(uint24(body + 12)));
        if (part.x() + part.width() > uint24(24) + 1 || part.y() + part.height() > uint24(27) + 1) {
            throw new IOException("WebP frame lies outside the canvas");
        }
        return new Frame(part, body + FRAME_HEADER, body + data.getInt(body - 4));
    }

    // The reader reports the container's size but allocates what the chunks inside declare, so they have to agree.
    private void checkChunks(int width, int height) throws IOException {
        Set<String> seen = new HashSet<>();
        long end = end();
        long next;
        for (long at = EXTENDED_HEADER; at < end; at = next) {
            next = next(at, end);
            String type = type((int) at);
            int body = (int) at + 8;
            int length = data.getInt(body - 4);
            boolean valid = switch (type) {
                case "VP8 " -> seen.add("image")
                        && width == (data.getShort(body + 6) & DIMENSION)
                        && height == (data.getShort(body + 8) & DIMENSION);
                case "VP8L" -> seen.add("image") && width == losslessWidth(body) && height == losslessHeight(body);
                case "ALPH" -> seen.add(type) && ((bytes[body] & 3) != 0 || length > (long) width * height);
                case "ICCP" -> Integer.toUnsignedLong(Integer.reverseBytes(data.getInt(body))) <= length;
                default -> true;
            };
            if (!valid) {
                throw malformed(type);
            }
            if (type.equals("VP8L")) {
                checkLossless(body);
            } else if (type.equals("ALPH") && (bytes[body] & 3) == 1) {
                new Lossless(body + 1).check(width, height);
            }
        }
    }

    private long end() {
        return Math.min(bytes.length, 8 + Integer.toUnsignedLong(data.getInt(4)));
    }

    /** Where the chunk after this one starts, once this one is known to fit. */
    private long next(long at, long end) throws IOException {
        long length = Integer.toUnsignedLong(data.getInt((int) at + 4));
        if (at + 8 + length > end) {
            throw malformed(type((int) at));
        }
        return at + 8 + length + (length & 1);
    }

    private static IOException malformed(String type) {
        return new IOException("Malformed WebP " + type + " chunk");
    }

    private void checkLossless(int body) throws IOException {
        new Lossless(body + 5).check(losslessWidth(body), losslessHeight(body));
    }

    private int losslessWidth(int body) {
        return (data.getInt(body + 1) & DIMENSION) + 1;
    }

    private int losslessHeight(int body) {
        return (data.getInt(body + 1) >>> 14 & DIMENSION) + 1;
    }

    private String type(int at) {
        return new String(bytes, at, 4, StandardCharsets.ISO_8859_1);
    }

    private int uint24(int at) {
        return Short.toUnsignedInt(data.getShort(at)) | Byte.toUnsignedInt(data.get(at + 2)) << 16;
    }

    /** Walks a lossless bitstream up to its pixels; running off the array means that the file is cut off. */
    private final class Lossless {
        private long bit;

        Lossless(int start) {
            bit = start * 8L;
        }

        void check(int width, int height) throws IOException {
            Set<Integer> transforms = new HashSet<>();
            int packedWidth = width;
            while (bits(1) == 1) {
                int transform = bits(2);
                // The reader applies every repetition to the whole image, and one takes only three bits.
                if (!transforms.add(transform)) {
                    throw new IOException("WebP repeats a transform");
                }
                switch (transform) {
                    case 0, 1 -> {
                        int blockBits = bits(3) + 2;
                        highestCode(blocks(packedWidth, blockBits), blocks(height, blockBits));
                    }
                    case 3 -> {
                        int colors = bits(8) + 1;
                        highestCode(colors, 1);
                        packedWidth = blocks(packedWidth, colors > 16 ? 0 : colors > 4 ? 1 : colors > 2 ? 2 : 3);
                    }
                    default -> {
                    }
                }
            }
            int cacheSize = cacheSize();
            int groups = 1;
            if (bits(1) == 1) {
                int blockBits = bits(3) + 2;
                groups = highestCode(blocks(packedWidth, blockBits), blocks(height, blockBits)) + 1;
            }
            if (groups > MAX_CODE_GROUPS) {
                throw new IOException("WebP has " + groups + " code groups, allowed are " + MAX_CODE_GROUPS);
            }
            for (int i = 0; i < groups; i++) {
                codeGroup(cacheSize);
            }
        }

        // Red and green hold a group's number; repeated and cached pixels only bring back earlier ones.
        private int highestCode(int width, int height) throws IOException {
            Code[] group = codeGroup(cacheSize());
            int highest = 0;
            int left = width * height;
            while (left > 0) {
                int symbol = next(group[0]);
                if (symbol < LITERALS) {
                    highest = Math.max(highest, next(group[1]) << 8 | symbol);
                    next(group[2]);
                    next(group[3]);
                    left--;
                } else if (symbol < LITERALS + LENGTHS) {
                    left -= length(symbol - LITERALS);
                    int distance = next(group[4]);
                    if (distance >= DISTANCES) {
                        throw new IOException("Malformed WebP distance");
                    }
                    length(distance);
                } else {
                    left--;
                }
            }
            if (left < 0) {
                throw new IOException("Malformed WebP repetition");
            }
            return highest;
        }

        private int length(int prefix) {
            if (prefix < 4) {
                return prefix + 1;
            }
            int extra = prefix - 2 >> 1;
            return (2 + (prefix & 1) << extra) + bits(extra) + 1;
        }

        private int cacheSize() throws IOException {
            if (bits(1) == 0) {
                return 0;
            }
            int cacheBits = bits(4);
            if (cacheBits < 1 || cacheBits > 11) {
                throw new IOException("Malformed WebP color cache");
            }
            return 1 << cacheBits;
        }

        private Code[] codeGroup(int cacheSize) throws IOException {
            return new Code[]{code(LITERALS + LENGTHS + cacheSize), code(LITERALS), code(LITERALS), code(LITERALS), code(DISTANCES)};
        }

        private Code code(int symbols) throws IOException {
            if (bits(1) == 1) {
                boolean two = bits(1) == 1;
                int first = bits(bits(1) == 1 ? 8 : 1);
                return two ? new Code(new int[]{0, 2}, new int[]{first, bits(8)}) : new Code(new int[]{1}, new int[]{first});
            }
            int[] lengths = new int[symbols];
            int[] lengthLengths = new int[CODE_LENGTH_ORDER.length];
            int count = bits(4) + 4;
            for (int i = 0; i < count; i++) {
                lengthLengths[CODE_LENGTH_ORDER[i]] = bits(3);
            }
            Code lengthCode = code(lengthLengths);
            int coded = bits(1) == 1 ? 2 + bits(2 + 2 * bits(3)) : symbols;
            int previous = 8;
            for (int i = 0; i < symbols && coded > 0; coded--) {
                int length = next(lengthCode);
                if (length <= MAX_CODE_LENGTH) {
                    lengths[i++] = length;
                    previous = length == 0 ? previous : length;
                } else {
                    int repeat = length == 16 ? 3 + bits(2) : length == 17 ? 3 + bits(3) : 11 + bits(7);
                    Arrays.fill(lengths, i, i + repeat, length == 16 ? previous : 0);
                    i += repeat;
                }
            }
            return code(lengths);
        }

        // The reader accepts incomplete codes and decodes them in its own way, so the walk could lose track of it.
        private Code code(int[] lengths) throws IOException {
            int[] counts = new int[MAX_CODE_LENGTH + 1];
            for (int length : lengths) {
                counts[length]++;
            }
            int[] symbols = new int[lengths.length - counts[0]];
            counts[0] = 0;
            int[] next = new int[MAX_CODE_LENGTH + 1];
            int space = 1 << MAX_CODE_LENGTH;
            for (int length = 1; length <= MAX_CODE_LENGTH; length++) {
                next[length] = next[length - 1] + counts[length - 1];
                space -= counts[length] << MAX_CODE_LENGTH - length;
            }
            for (int symbol = 0; symbol < lengths.length; symbol++) {
                if (lengths[symbol] > 0) {
                    symbols[next[lengths[symbol]]++] = symbol;
                }
            }
            if (symbols.length == 1) {
                return new Code(new int[]{1}, symbols);
            }
            if (space != 0) {
                throw new IOException("Malformed WebP code");
            }
            return new Code(counts, symbols);
        }

        private int next(Code code) {
            int value = 0;
            int first = 0;
            int index = 0;
            for (int length = 0; ; length++) {
                int count = code.counts[length];
                if (value - first < count) {
                    return code.symbols[index + value - first];
                }
                index += count;
                first = first + count << 1;
                value = value << 1 | bits(1);
            }
        }

        private static int blocks(int size, int blockBits) {
            return size + (1 << blockBits) - 1 >> blockBits;
        }

        private int bits(int count) {
            int value = 0;
            for (int i = 0; i < count; i++, bit++) {
                value |= (bytes[(int) (bit >> 3)] >> (int) (bit & 7) & 1) << i;
            }
            return value;
        }
    }

    /** How a frame is drawn, and where the chunks of its image are in the file. */
    record Frame(ChatImage.Part part, int start, int end) {
    }

    /** A canonical Huffman code: how many symbols have each length, and the symbols in the order of their codes. */
    private record Code(int[] counts, int[] symbols) {
    }
}
