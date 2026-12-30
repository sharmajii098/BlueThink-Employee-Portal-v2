package EmployeeManagementSystem.service.feed;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class FeedMediaRulesTest {
    private static byte[] box(String type, byte[] payload) {
        ByteBuffer b = ByteBuffer.allocate(8 + payload.length);
        b.putInt(8 + payload.length).put(type.getBytes(StandardCharsets.ISO_8859_1)).put(payload);
        return b.array();
    }
    private static byte[] mvhd(int version, long timescale, long duration) {
        ByteBuffer b = ByteBuffer.allocate(version == 1 ? 112 : 100);
        b.put((byte) version).put(new byte[3]);
        if (version == 1) { b.putLong(0).putLong(0).putInt((int) timescale).putLong(duration); }
        else { b.putInt(0).putInt(0).putInt((int) timescale).putInt((int) duration); }
        return box("mvhd", b.array());
    }
    private static byte[] movie(boolean moovFirst, byte[] mvhd) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(box("ftyp", "isom\0\0\2\0isomiso2".getBytes(StandardCharsets.ISO_8859_1)));
        byte[] moov = box("moov", mvhd);
        byte[] mdat = box("mdat", new byte[2048]);
        if (moovFirst) { out.write(moov); out.write(mdat); } else { out.write(mdat); out.write(moov); }
        return out.toByteArray();
    }

    @Test void readsVideoLengthWhereverTheIndexIs() throws Exception {
        assertEquals(94.0, FeedMediaRules.durationSeconds(movie(true, mvhd(0, 1000, 94_000))), 0.001);
        assertEquals(130.0, FeedMediaRules.durationSeconds(movie(false, mvhd(0, 600, 78_000))), 0.001);
        assertEquals(2.5, FeedMediaRules.durationSeconds(movie(false, mvhd(1, 90_000, 225_000))), 0.001);
    }

    @Test void refusesFilesItCannotRead() throws Exception {
        assertEquals(-1, FeedMediaRules.durationSeconds(new byte[64]));
        byte[] cut = movie(false, mvhd(0, 1000, 5000));
        assertEquals(-1, FeedMediaRules.durationSeconds(java.util.Arrays.copyOf(cut, cut.length - 20)));
        assertEquals(-1, FeedMediaRules.durationSeconds(movie(true, mvhd(0, 0, 5000))));
        byte[] liar = box("ftyp", new byte[8]);
        liar = java.util.Arrays.copyOf(liar, 40); ByteBuffer.wrap(liar, 16, 8).putInt(0x7fffffff).put("moov".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(-1, FeedMediaRules.durationSeconds(liar));
    }

    @Test void decidesImageTypeFromTheBytes() {
        byte[] jpeg = new byte[16]; jpeg[0] = (byte) 0xFF; jpeg[1] = (byte) 0xD8; jpeg[2] = (byte) 0xFF;
        assertEquals("image/jpeg", FeedMediaRules.imageType(jpeg));
        byte[] png = {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 0};
        assertEquals("image/png", FeedMediaRules.imageType(png));
        byte[] webp = "RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1);
        assertEquals("image/webp", FeedMediaRules.imageType(webp));
        assertNull(FeedMediaRules.imageType("<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8)));
        assertNull(FeedMediaRules.imageType("%PDF-1.7 fake image".getBytes(StandardCharsets.UTF_8)));
    }

    @Test void cleansPostText() {
        assertEquals("Hello\nteam", FeedService.clean("  Hello\r\nteam\u0000  ", 100));
        assertEquals("a\n\n\nb", FeedService.clean("a\n\n\n\n\n\nb", 100));
        assertEquals("abc", FeedService.clean("abcdef", 3));
        assertEquals("", FeedService.clean(null, 10));
    }
}
