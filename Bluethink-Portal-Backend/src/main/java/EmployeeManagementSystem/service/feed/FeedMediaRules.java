package EmployeeManagementSystem.service.feed;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * Structural checks for Company Feed uploads. They decide the stored content type from the
 * file's own bytes, never from the browser, and supplement (never replace) malware scanning.
 */
public final class FeedMediaRules {
    private FeedMediaRules() { }

    public static final Map<String, String> IMAGE_TYPES = Map.of(
            "jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "webp", "image/webp");
    public static final Map<String, String> VIDEO_TYPES = Map.of(
            "mp4", "video/mp4", "mov", "video/quicktime");

    public static String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT).trim();
    }

    /** Returns the image content type the bytes really are, or null. */
    public static String imageType(byte[] b) {
        if (b == null || b.length < 12) return null;
        if ((b[0] & 255) == 0xFF && (b[1] & 255) == 0xD8 && (b[2] & 255) == 0xFF) return "image/jpeg";
        byte[] png = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        boolean isPng = true;
        for (int i = 0; i < png.length; i++) if (b[i] != png[i]) { isPng = false; break; }
        if (isPng) return "image/png";
        if (ascii(b, 0, 4).equals("RIFF") && ascii(b, 8, 4).equals("WEBP")) return "image/webp";
        return null;
    }

    /** True when the bytes are an ISO base media file (MP4 / QuickTime): a top-level 'ftyp' box. */
    public static boolean isIsoMedia(byte[] b) {
        return b != null && b.length >= 12 && ascii(b, 4, 4).equals("ftyp");
    }

    /**
     * Reads the movie duration in seconds from the 'mvhd' box inside the top-level 'moov' box.
     * Returns -1 when the structure cannot be read; callers then refuse the file.
     */
    public static double durationSeconds(byte[] b) {
        if (!isIsoMedia(b)) return -1;
        long moov = findBox(b, 0, b.length, "moov");
        if (moov < 0) return -1;
        long[] moovBox = box(b, (int) moov, b.length);
        if (moovBox == null) return -1;
        int start = (int) (moov + moovBox[1]);
        int end = (int) Math.min(b.length, moov + moovBox[0]);
        long mvhd = findBox(b, start, end, "mvhd");
        if (mvhd < 0) return -1;
        long[] mvhdBox = box(b, (int) mvhd, end);
        if (mvhdBox == null) return -1;
        int p = (int) (mvhd + mvhdBox[1]);
        if (p + 4 > end) return -1;
        int version = b[p] & 255;
        long timescale;
        long duration;
        if (version == 1) {
            if (p + 32 > end) return -1;
            timescale = u32(b, p + 20);
            duration = u64(b, p + 24);
        } else {
            if (p + 20 > end) return -1;
            timescale = u32(b, p + 12);
            duration = u32(b, p + 16);
        }
        if (timescale <= 0 || duration < 0 || duration == 0xFFFFFFFFL) return -1;
        return (double) duration / (double) timescale;
    }

    /** Offset of the first box of the given type between start and end, or -1. */
    static long findBox(byte[] b, int start, int end, String type) {
        int p = start;
        int guard = 0;
        while (p + 8 <= end && guard++ < 10_000) {
            long[] info = box(b, p, end);
            if (info == null) return -1;
            if (ascii(b, p + 4, 4).equals(type)) return p;
            long next = p + info[0];
            if (next <= p || next > end) return -1;
            p = (int) next;
        }
        return -1;
    }

    /** {size, headerLength} for the box at p, or null when the size is invalid. */
    static long[] box(byte[] b, int p, int end) {
        if (p + 8 > end) return null;
        long size = u32(b, p);
        int header = 8;
        if (size == 1) {
            if (p + 16 > end) return null;
            size = u64(b, p + 8);
            header = 16;
        } else if (size == 0) {
            size = (long) end - p;
        }
        if (size < header || p + size > end) return null;
        return new long[]{size, header};
    }

    private static long u32(byte[] b, int p) {
        return ((long) (b[p] & 255) << 24) | ((long) (b[p + 1] & 255) << 16) | ((long) (b[p + 2] & 255) << 8) | (b[p + 3] & 255);
    }

    private static long u64(byte[] b, int p) {
        long high = u32(b, p);
        long low = u32(b, p + 4);
        if (high > 0x7FFFFFFFL) return -1;
        return (high << 32) | low;
    }

    private static String ascii(byte[] b, int p, int n) {
        if (p < 0 || p + n > b.length) return "";
        return new String(b, p, n, StandardCharsets.ISO_8859_1);
    }
}
