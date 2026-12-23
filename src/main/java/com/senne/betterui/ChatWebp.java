package com.senne.betterui;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Rejects WebP files on which the TwelveMonkeys reader would run for hours or allocate without a limit. */
final class ChatWebp {
    // The most that libwebp writes; the format allows 65536, for which the reader needs hundreds of megabytes.
    static final int MAX_CODE_GROUPS = 2600;

    private static final int FIRST_CHUNK = 12;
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

    static void check(byte[] bytes) throws IOException {
        ChatWebp webp = new ChatWebp(bytes);
        switch (webp.type(FIRST_CHUNK)) {
            case "VP8L" -> webp.checkLossless(FIRST_CHUNK + 8);
            case "VP8X" -> {
                long end = Math.min(bytes.length, 8 + Integer.toUnsignedLong(webp.data.getInt(4)));
                boolean animated = (bytes[20] & 2) != 0;
                webp.checkChunks(30, end, webp.uint24(24) + 1, webp.uint24(27) + 1, animated);
            }
            default -> {
            }
        }
    }

    // The reader reports the container's size but allocates what the chunks inside declare, so they have to agree.
    private void checkChunks(long at, long end, int width, int height, boolean animated) throws IOException {
        Set<String> seen = new HashSet<>();
        while (at < end) {
            String type = type((int) at);
            int body = (int) at + 8;
            long length = Integer.toUnsignedLong(data.getInt(body - 4));
            boolean valid = body + length <= end;
            if (valid) {
                switch (type) {
                    case "ANMF" -> {
                        // Only the first frame is decoded.
                        if (animated && seen.add(type)) {
                            checkChunks(body + 16, body + length, uint24(body + 6) + 1, uint24(body + 9) + 1, false);
                        }
                    }
                    case "VP8 " -> valid = seen.add("image")
                            && width == (data.getShort(body + 6) & DIMENSION)
                            && height == (data.getShort(body + 8) & DIMENSION);
                    case "VP8L" -> {
                        valid = seen.add("image") && width == losslessWidth(body) && height == losslessHeight(body);
                        if (valid) {
                            checkLossless(body);
                        }
                    }
                    case "ALPH" -> {
                        valid = seen.add(type);
                        boolean compressed = (bytes[body] & 3) == 1;
                        if (valid && compressed) {
                            new Lossless(body + 1).check(width, height);
                        }
                    }
                    case "ICCP" -> valid = Integer.toUnsignedLong(Integer.reverseBytes(data.getInt(body))) <= length;
                    default -> {
                    }
                }
            }
            if (!valid) {
                throw new IOException("Malformed WebP " + type + " chunk");
            }
            at = body + length + (length & 1);
        }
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

    /** A canonical Huffman code: how many symbols have each length, and the symbols in the order of their codes. */
    private record Code(int[] counts, int[] symbols) {
    }
}
