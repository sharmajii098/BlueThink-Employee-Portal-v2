package EmployeeManagementSystem.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ProfilePhotoSafety {

    private static final long MAX_SIZE = 5L * 1024L * 1024L;

    private final boolean scanRequired;
    private final String host;
    private final int port;
    private final Path root;

    public ProfilePhotoSafety(
        @Value("${chat.antivirus.required:true}") boolean scanRequired,
        @Value("${chat.antivirus.host:127.0.0.1}") String host,
        @Value("${chat.antivirus.port:3310}") int port,
        @Value("${app.profile-photo.dir:uploads/profile-photos}") String dir
    ) {
        this.scanRequired = scanRequired;
        this.host = host;
        this.port = port;
        this.root = Paths.get(dir).toAbsolutePath().normalize();
    }

    public record VerifiedPhoto(byte[] bytes, String extension) {}

    public VerifiedPhoto validate(MultipartFile file) throws IOException {

        if (file == null || file.isEmpty() || file.getSize() > MAX_SIZE) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Profile image must be between 1 byte and 5 MB."
            );
        }

        String name = AttachmentScanClient.safeFilename(
            file.getOriginalFilename()
        );

        String ext = name.contains(".")
            ? name.substring(name.lastIndexOf('.') + 1)
                .toLowerCase(Locale.ROOT)
            : "";

        byte[] bytes = file.getBytes();

        if (bytes.length == 0 || bytes.length > MAX_SIZE) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid profile image size."
            );
        }

        boolean valid = switch (ext) {
            case "jpg", "jpeg", "png" ->
                ChatFileRules.matches(ext, bytes);
            case "webp" -> validWebp(bytes);
            default -> false;
        };

        if (!valid) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Use a valid JPG, PNG or WEBP profile image."
            );
        }

        try {
            if (!"OK".equals(scan(bytes))) {
                throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Profile image rejected by malware scanning."
                );
            }
        } catch (IOException error) {
            if (scanRequired) {
                throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Malware scanner unavailable; upload blocked."
                );
            }
        }

        return new VerifiedPhoto(
            bytes,
            ext.equals("jpeg") ? ".jpg" : "." + ext
        );
    }

    private boolean validWebp(byte[] b) {

        if (b.length < 20) return false;

        if (b[0] != 'R' || b[1] != 'I' ||
            b[2] != 'F' || b[3] != 'F' ||
            b[8] != 'W' || b[9] != 'E' ||
            b[10] != 'B' || b[11] != 'P') return false;

        long size = (b[4] & 255L)
            | ((b[5] & 255L) << 8)
            | ((b[6] & 255L) << 16)
            | ((b[7] & 255L) << 24);

        if (size + 8L != b.length) return false;

        return b[12] == 'V' && b[13] == 'P' &&
            ((b[14] == '8' &&
                (b[15] == ' ' || b[15] == 'L' || b[15] == 'X')));
    }

    protected String scan(byte[] bytes) throws IOException {
        return AttachmentScanClient.scan(bytes, host, port);
    }

    public String store(String userId, VerifiedPhoto photo)
        throws IOException {

        Files.createDirectories(root);

        String safeId = userId == null
            ? "profile"
            : userId.replaceAll("[^A-Za-z0-9_-]", "_");

        if (safeId.length() > 80) {
            safeId = safeId.substring(0, 80);
        }

        String filename = safeId + "_" + UUID.randomUUID()
            + photo.extension();

        Path target = root.resolve(filename).normalize();

        if (!target.getParent().equals(root)) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid profile image filename."
            );
        }

        Files.write(
            target,
            photo.bytes(),
            StandardOpenOption.CREATE_NEW
        );

        return filename;
    }
}