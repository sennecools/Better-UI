package com.senne.betterui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

/** Splits an animated PNG into files of one frame each, because the JDK's reader only knows the static image. */
final class ChatApng {
    private static final int SIGNATURE = 8;
    // The length and type before the content of a chunk, and the checksum after it.
    private static final int CHUNK_OVERHEAD = 12;
    private static final int HEADER = SIGNATURE + 8;
    private static final int HEADER_LENGTH = 13;
    private static final int CONTROL_LENGTH = 26;
    private static final int SEQUENCE_LENGTH = 4;
    private static final int MAX_PALETTE_LENGTH = 3 * 256;
    private static final int MAX_TRANSPARENCY_LENGTH = 256;

    private final byte[] bytes;
    private final ByteBuffer data;
    private final int width;
    private final int height;
    // The palette and transparency chunks, which every frame shares.
    private final ByteArrayOutputStream colors = new ByteArrayOutputStream();
    private final List<Frame> frames;

    /** Checks the whole structure of the file, but keeps no more frames than the limit. */
    ChatApng(byte[] bytes, int limit) throws IOException {
        this.bytes = bytes;
        data = ByteBuffer.wrap(bytes);
        require(type(SIGNATURE).equals("IHDR") && data.getInt(SIGNATURE) == HEADER_LENGTH, "IHDR");
        width = data.getInt(HEADER);
        height = data.getInt(HEADER + 4);
        ChatImage.checkSize(width, height);
        frames = findFrames(limit);
    }

    /** Whether an animation is declared before the static image; a file too damaged to tell is left to the JDK's reader. */
    static boolean animated(byte[] bytes) {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        long at = SIGNATURE;
        while (at + CHUNK_OVERHEAD <= bytes.length) {
            switch (type(bytes, (int) at)) {
                case "acTL" -> {
                    return true;
                }
                case "IDAT" -> {
                    return false;
                }
                default -> at += CHUNK_OVERHEAD + Integer.toUnsignedLong(data.getInt((int) at));
            }
        }
        return false;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    /** At least one frame, each inside the canvas; the static image is only among them when the file says so. */
    List<Frame> frames() {
        return frames;
    }

    /** A frame as a PNG of its own. */
    byte[] still(Frame frame) {
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        for (int at = frame.start; at < frame.end; at += CHUNK_OVERHEAD + data.getInt(at)) {
            int length = data.getInt(at);
            switch (type(at)) {
                case "IDAT" -> image.write(bytes, at + 8, length);
                case "fdAT" -> image.write(bytes, at + 8 + SEQUENCE_LENGTH, length - SEQUENCE_LENGTH);
                default -> {
                }
            }
        }
        byte[] header = ByteBuffer.allocate(HEADER_LENGTH).put(bytes, HEADER, HEADER_LENGTH)
                .putInt(0, frame.part.width()).putInt(4, frame.part.height()).array();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(bytes, 0, SIGNATURE);
        writeChunk(file, "IHDR", header);
        file.writeBytes(colors.toByteArray());
        writeChunk(file, "IDAT", image.toByteArray());
        writeChunk(file, "IEND", new byte[0]);
        return file.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream file, String type, byte[] content) {
        byte[] name = type.getBytes(StandardCharsets.ISO_8859_1);
        CRC32 checksum = new CRC32();
        checksum.update(name);
        checksum.update(content);
        file.writeBytes(ByteBuffer.allocate(4).putInt(content.length).array());
        file.writeBytes(name);
        file.writeBytes(content);
        file.writeBytes(ByteBuffer.allocate(4).putInt((int) checksum.getValue()).array());
    }

    private List<Frame> findFrames(int limit) throws IOException {
        List<Frame> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        ChatImage.Part part = null;
        int start = 0;
        int count = 0;
        int declared = 0;
        int sequence = 0;
        String previous = "IHDR";
        int at = next(SIGNATURE);
        while (true) {
            int next = next(at);
            int length = data.getInt(at);
            int body = at + 8;
            String type = type(at);
            switch (type) {
                case "PLTE", "tRNS" -> {
                    // Every frame gets a copy, so a large one would multiply.
                    int allowed = type.equals("PLTE") ? MAX_PALETTE_LENGTH : MAX_TRANSPARENCY_LENGTH;
                    require(length <= allowed && !seen.contains("IDAT") && seen.add(type), type);
                    colors.write(bytes, at, next - at);
                }
                case "acTL" -> {
                    require(length == 8 && data.getInt(body) > 0 && seen.add(type), type);
                    declared = data.getInt(body);
                }
                case "IDAT" -> {
                    boolean first = seen.add(type);
                    require(first || previous.equals(type), type);
                    if (first && part != null) {
                        start = at;
                    }
                }
                case "fdAT" -> {
                    require(length >= SEQUENCE_LENGTH && data.getInt(body) == sequence++, type);
                    require(seen.contains("IDAT") && part != null, type);
                    if (start == 0) {
                        start = at;
                    }
                    require(type(start).equals(type), type);
                }
                case "fcTL", "IEND" -> {
                    if (part != null) {
                        if (start == 0) {
                            throw new IOException("APNG frame has no image");
                        }
                        if (count++ < limit) {
                            found.add(new Frame(part, start, at));
                        }
                    }
                    if (type.equals("IEND")) {
                        if (count != declared) {
                            throw new IOException("APNG has " + count + " frames, but declares " + declared);
                        }
                        return found;
                    }
                    require(length == CONTROL_LENGTH && data.getInt(body) == sequence++, type);
                    part = part(body);
                    start = 0;
                    // This one describes the static image, which always fills the canvas.
                    require(seen.contains("IDAT") || part.width() == width && part.height() == height, type);
                }
                default -> {
                }
            }
            previous = type;
            at = next;
        }
    }

    private ChatImage.Part part(int body) throws IOException {
        int partWidth = data.getInt(body + 4);
        int partHeight = data.getInt(body + 8);
        int x = data.getInt(body + 12);
        int y = data.getInt(body + 16);
        if (partWidth < 1 || partHeight < 1 || x < 0 || y < 0 || partWidth > width - x || partHeight > height - y) {
            throw new IOException("APNG frame lies outside the canvas");
        }
        int delay = Short.toUnsignedInt(data.getShort(body + 20));
        int unitsPerSecond = Short.toUnsignedInt(data.getShort(body + 22));
        int blending = bytes[body + 25];
        require(blending == 0 || blending == 1, "fcTL");
        return new ChatImage.Part(x, y, partWidth, partHeight, blending == 1, disposal(bytes[body + 24]),
                ChatImage.Part.shownMillis(delay * 1000 / (unitsPerSecond == 0 ? 100 : unitsPerSecond)));
    }

    private static ChatImage.Disposal disposal(int method) throws IOException {
        return switch (method) {
            case 0 -> ChatImage.Disposal.KEEP;
            case 1 -> ChatImage.Disposal.CLEAR;
            case 2 -> ChatImage.Disposal.RESTORE;
            default -> throw malformed("fcTL");
        };
    }

    /** Where the chunk after this one starts, once this one is known to fit. */
    private int next(int at) throws IOException {
        long next = at + CHUNK_OVERHEAD + Integer.toUnsignedLong(data.getInt(at));
        require(next <= bytes.length, type(at));
        return (int) next;
    }

    private String type(int at) {
        return type(bytes, at);
    }

    private static String type(byte[] bytes, int at) {
        return new String(bytes, at + 4, 4, StandardCharsets.ISO_8859_1);
    }

    private static void require(boolean valid, String type) throws IOException {
        if (!valid) {
            throw malformed(type);
        }
    }

    private static IOException malformed(String type) {
        return new IOException("Malformed PNG " + type + " chunk");
    }

    /** How a frame is drawn, and where the chunks of its image are in the file. */
    record Frame(ChatImage.Part part, int start, int end) {
    }
}
