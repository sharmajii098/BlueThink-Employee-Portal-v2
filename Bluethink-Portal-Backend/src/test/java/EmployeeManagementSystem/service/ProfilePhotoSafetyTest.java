package EmployeeManagementSystem.service;

import java.io.IOException;
import java.util.Base64;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class ProfilePhotoSafetyTest {

    @TempDir
    Path temp;

    private byte[] png() {
        return Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aG9sAAAAASUVORK5CYII="
        );
    }

    private ProfilePhotoSafety helper(
        String verdict, boolean unavailable
    ) {
        return new ProfilePhotoSafety(
            true, "localhost", 3310, temp.toString()
        ) {
            @Override
            protected String scan(byte[] bytes) throws IOException {
                if (unavailable) throw new IOException("Unavailable");
                return verdict;
            }
        };
    }

    private MockMultipartFile file(
        String name, byte[] bytes
    ) {
        return new MockMultipartFile(
            "file", name, "application/octet-stream", bytes
        );
    }

    @Test
    void validPngIsAccepted() throws Exception {
        assertEquals(".png",
            helper("OK", false)
                .validate(file("photo.png", png()))
                .extension());
    }

    @Test
    void extensionMismatchIsRejected() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", false)
                .validate(file("photo.jpg", png()))
        );
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void unsupportedExtensionIsRejected() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", false)
                .validate(file("photo.exe", png()))
        );
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void malwareVerdictRejectsUpload() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("FOUND", false)
                .validate(file("photo.png", png()))
        );
        assertEquals(422, error.getStatusCode().value());
    }

    @Test
    void scannerUnavailableFailsClosed() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", true)
                .validate(file("photo.png", png()))
        );
        assertEquals(503, error.getStatusCode().value());
    }

    @Test
    void emptyImageIsRejected() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", false)
                .validate(file("photo.png", new byte[0]))
        );
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void oversizedImageIsRejected() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", false)
                .validate(file("photo.png",
                    new byte[5 * 1024 * 1024 + 1]))
        );
        assertEquals(400, error.getStatusCode().value());
    }

    @Test
    void storageUsesSafeFilenameAndConfiguredDirectory()
        throws Exception {

        var safety = helper("OK", false);
        var photo = safety.validate(file("photo.png", png()));
        String filename = safety.store("../../TEST", photo);

        assertFalse(filename.contains("/"));
        assertFalse(filename.contains("\\"));
        assertTrue(java.nio.file.Files.isRegularFile(
            temp.resolve(filename)
        ));
    }

    @Test
    void malformedWebpIsRejected() {
        var error = assertThrows(
            ResponseStatusException.class,
            () -> helper("OK", false)
                .validate(file("photo.webp", new byte[20]))
        );
        assertEquals(400, error.getStatusCode().value());
    }
}