package EmployeeManagementSystem.service.feed;

import EmployeeManagementSystem.entity.feed.FeedMedia;
import EmployeeManagementSystem.service.AttachmentScanClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Checks, virus-scans and stores Company Feed photos and videos outside the database.
 * Files live next to the Team Chat files (for example /data/feed beside /data/chat).
 */
@Component
public class FeedMediaStore {
    private static final Logger log = LoggerFactory.getLogger(FeedMediaStore.class);
    public static final int MAX_IMAGES = 10;
    static final long MAX_POSTER_BYTES = 1024L * 1024L;

    private final Path root;
    private final boolean scanRequired;
    private final String scanHost;
    private final int scanPort;
    private final long maxImageBytes;
    private final long maxVideoBytes;
    private final int maxVideoSeconds;

    public FeedMediaStore(@Value("${feed.media.dir:}") String mediaDir,
                          @Value("${chat.attachments.dir:uploads/chat}") String chatDir,
                          @Value("${chat.antivirus.required:true}") boolean scanRequired,
                          @Value("${chat.antivirus.host:127.0.0.1}") String scanHost,
                          @Value("${chat.antivirus.port:3310}") int scanPort,
                          @Value("${feed.image.max-bytes:10485760}") long maxImageBytes,
                          @Value("${feed.video.max-bytes:18874368}") long maxVideoBytes,
                          @Value("${feed.video.max-seconds:120}") int maxVideoSeconds) throws IOException {
        Path chat = Paths.get(chatDir).toAbsolutePath().normalize();
        Path chosen = mediaDir == null || mediaDir.isBlank()
                ? (chat.getParent() == null ? chat.resolve("feed") : chat.getParent().resolve("feed"))
                : Paths.get(mediaDir);
        this.root = chosen.toAbsolutePath().normalize();
        Files.createDirectories(root);
        this.scanRequired = scanRequired;
        this.scanHost = scanHost;
        this.scanPort = scanPort;
        // The scanner and the web server accept 20 MB per request, so the limits are capped below that.
        this.maxImageBytes = Math.min(Math.max(1, maxImageBytes), 10L * 1024 * 1024);
        this.maxVideoBytes = Math.min(Math.max(1, maxVideoBytes), 18L * 1024 * 1024);
        this.maxVideoSeconds = Math.max(1, Math.min(600, maxVideoSeconds));
    }

    public long maxImageBytes() { return maxImageBytes; }
    public long maxVideoBytes() { return maxVideoBytes; }
    public int maxVideoSeconds() { return maxVideoSeconds; }

    public record Upload(byte[] bytes, String fileName, byte[] poster) { }

    public record Stored(String kind, String contentType, long sizeBytes, String sha256, String storageName,
                         String posterStorageName, Integer durationSeconds, String scanStatus) { }

    public Stored save(Upload upload) {
        byte[] bytes = upload == null ? null : upload.bytes();
        if (bytes == null || bytes.length == 0) throw bad("Choose a photo or a video.");
        String imageType = FeedMediaRules.imageType(bytes);
        String kind;
        String contentType;
        Integer seconds = null;
        if (imageType != null) {
            if (bytes.length > maxImageBytes) throw bad("Photos must be " + mb(maxImageBytes) + " or smaller.");
            kind = "IMAGE";
            contentType = imageType;
        } else if (FeedMediaRules.isIsoMedia(bytes)) {
            if (bytes.length > maxVideoBytes) throw bad("Videos must be " + mb(maxVideoBytes) + " or smaller. Trim the video or record at a lower quality.");
            double length = FeedMediaRules.durationSeconds(bytes);
            if (length < 0) throw bad("The video length could not be read. Try saving it as an MP4 file.");
            if (length > maxVideoSeconds + 1) throw bad("Videos can be up to " + (maxVideoSeconds / 60) + " minutes long.");
            kind = "VIDEO";
            contentType = "mov".equals(FeedMediaRules.extension(upload.fileName())) ? "video/quicktime" : "video/mp4";
            seconds = (int) Math.round(length);
        } else {
            throw bad("Only JPG, PNG or WebP photos and MP4 or MOV videos can be shared.");
        }
        byte[] poster = "VIDEO".equals(kind) ? upload.poster() : null;
        if (poster != null && poster.length > 0) {
            if (poster.length > MAX_POSTER_BYTES || !"image/jpeg".equals(FeedMediaRules.imageType(poster))) poster = null;
        } else {
            poster = null;
        }
        String status = scan(bytes);
        if (poster != null && !"CLEAN".equals(scan(poster)) && scanRequired) poster = null;
        String name = UUID.randomUUID().toString();
        String posterName = poster == null ? null : UUID.randomUUID().toString();
        try {
            Files.write(resolve(name), bytes, StandardOpenOption.CREATE_NEW);
            if (posterName != null) Files.write(resolve(posterName), poster, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            deleteFiles(name, posterName);
            log.error("Company Feed file could not be stored: {}", e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.INSUFFICIENT_STORAGE, "The file could not be saved. Please try again.");
        }
        return new Stored(kind, contentType, bytes.length, sha256(bytes), name, posterName, seconds, status);
    }

    /** Scans with ClamAV; refuses infected files, and refuses all files while the scanner is required but down. */
    private String scan(byte[] bytes) {
        try {
            String verdict = AttachmentScanClient.scan(bytes, scanHost, scanPort, 20 * 1024 * 1024, 60_000);
            if ("OK".equals(verdict)) return "CLEAN";
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "This file was rejected by the virus scanner.");
        } catch (IOException unavailable) {
            if (scanRequired) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The virus scanner is not available right now, so uploads are paused for safety. Please try again later.");
            return "UNSCANNED";
        }
    }

    public boolean servable(String scanStatus) {
        return "CLEAN".equals(scanStatus) || ("UNSCANNED".equals(scanStatus) && !scanRequired);
    }

    public Path file(FeedMedia m, boolean poster) {
        String name = poster ? m.getPosterStorageName() : m.getStorageName();
        if (name == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This file is not available.");
        Path f = resolve(name);
        if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This file is not available.");
        return f;
    }

    public void deleteFiles(FeedMedia m) { deleteFiles(m.getStorageName(), m.getPosterStorageName()); }

    public void deleteFiles(String storageName, String posterStorageName) {
        for (String n : new String[]{storageName, posterStorageName}) {
            if (n == null) continue;
            try { Files.deleteIfExists(resolve(n)); }
            catch (IOException | RuntimeException e) { log.warn("Company Feed file was not removed: {}", e.getClass().getSimpleName()); }
        }
    }

    private Path resolve(String storageName) {
        if (storageName == null || !storageName.matches("[0-9a-f-]{36}")) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This file is not available.");
        Path f = root.resolve(storageName).normalize();
        if (!root.equals(f.getParent())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This file is not available.");
        return f;
    }

    private static String mb(long bytes) { return (bytes / (1024 * 1024)) + " MB"; }

    private static String sha256(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
