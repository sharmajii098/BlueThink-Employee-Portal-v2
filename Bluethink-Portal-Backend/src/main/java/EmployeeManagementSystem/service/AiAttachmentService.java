package EmployeeManagementSystem.service;

import EmployeeManagementSystem.aiservice.AiPrivacyGuard;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Files attached to a BlueThink AI question. They are virus-scanned, read into text (or kept as a small image),
 * cleaned of ID, bank, card and contact numbers, and held in memory for 30 minutes for the person who attached
 * them only. Nothing is written to disk or to the database.
 */
@Service
public class AiAttachmentService {
    private static final Logger log = LoggerFactory.getLogger(AiAttachmentService.class);
    static final int MAX_FILE_BYTES = 10 * 1024 * 1024, MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    static final int MAX_TEXT_CHARS = 40_000, MAX_PER_PERSON = 5, MAX_PDF_PAGES = 60, MAX_SHEET_ROWS = 400, MAX_SHEETS = 5;
    static final Duration KEEP = Duration.ofMinutes(30);
    static final int UPLOADS_PER_HOUR = 30;

    public record Attachment(String id, String owner, String name, String kind, String mime, String text, byte[] image,
                             String note, Instant expiresAt) { }
    public record View(String id, String name, String kind, int characters, String note, Instant expiresAt) { }

    private final Map<String, Attachment> held = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final boolean scanRequired;
    private final String scanHost;
    private final int scanPort;

    public AiAttachmentService(@Value("${chat.antivirus.required:true}") boolean scanRequired,
                               @Value("${chat.antivirus.host:127.0.0.1}") String scanHost,
                               @Value("${chat.antivirus.port:3310}") int scanPort) {
        this.scanRequired = scanRequired; this.scanHost = scanHost; this.scanPort = scanPort;
    }

    public View attach(MultipartFile file) throws IOException {
        String owner = owner();
        purge();
        if (file == null || file.isEmpty()) throw bad("Choose a file to attach.");
        if (file.getSize() > MAX_FILE_BYTES) throw bad("Files can be up to 10 MB.");
        limitRate(owner);
        if (held.values().stream().filter(a -> a.owner().equals(owner)).count() >= MAX_PER_PERSON)
            throw bad("You can attach up to " + MAX_PER_PERSON + " files at a time. Remove one first.");
        byte[] bytes = file.getBytes();
        String name = AttachmentScanClient.safeFilename(Objects.requireNonNullElse(file.getOriginalFilename(), "file"));
        if (name.length() > 120) name = name.substring(0, 120);
        String type = kindOf(name, bytes);
        if (type == null) throw bad("Attach a PDF, Word (.docx), Excel (.xlsx), CSV or text file, or a JPG, PNG or WEBP photo.");
        scan(bytes);
        Attachment made;
        if (type.startsWith("image/")) {
            if (bytes.length > MAX_IMAGE_BYTES) throw bad("Photos can be up to 3 MB.");
            made = new Attachment(newId(), owner, name, "image", type, "", bytes,
                    "Photo. Do not attach ID cards, bank or card details.", Instant.now().plus(KEEP));
        } else {
            String raw;
            try {
                raw = extract(type, bytes);
            } catch (IOException | RuntimeException unreadable) {
                log.info("AI attachment could not be read: {}", unreadable.getClass().getSimpleName());
                throw bad("This file could not be read. If it is password-protected or damaged, save a clean copy and try again.");
            }
            String clean = AiPrivacyGuard.mask(raw.replace('\u0000', ' ')).strip();
            if (clean.isEmpty()) throw bad("No text was found in this file. If it is a scanned page, attach it as a photo instead.");
            String note = null;
            if (clean.length() > MAX_TEXT_CHARS) { clean = clean.substring(0, MAX_TEXT_CHARS); note = "Only the first part of this long file is used."; }
            if (!AiPrivacyGuard.inspect(clean).isEmpty())
                throw bad("This file contains ID, bank or card numbers that could not be hidden, so it was not shared with the AI.");
            if (clean.contains("[hidden]") && note == null) note = "Contact details and ID or bank numbers were hidden before sharing with the AI.";
            made = new Attachment(newId(), owner, name, "text", type, clean, null, note, Instant.now().plus(KEEP));
        }
        held.put(made.id(), made);
        return view(made);
    }

    /** The current person's attachments with these ids; a missing or expired one is reported, never skipped silently. */
    public List<Attachment> resolve(List<String> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        if (ids.size() > MAX_PER_PERSON) throw new IllegalArgumentException("Too many attached files.");
        String owner = owner();
        purge();
        List<Attachment> found = new ArrayList<>();
        for (String id : new LinkedHashSet<>(ids)) {
            Attachment a = id == null ? null : held.get(id);
            if (a == null || !a.owner().equals(owner))
                throw new IllegalArgumentException("An attached file has expired. Please attach it again.");
            found.add(a);
        }
        return found;
    }

    public void remove(String id) {
        String owner = owner();
        Attachment a = id == null ? null : held.get(id);
        if (a != null && a.owner().equals(owner)) held.remove(id);
    }

    static View view(Attachment a) {
        return new View(a.id(), a.name(), a.kind(), a.text().length(), a.note(), a.expiresAt());
    }

    /** Type from the name, confirmed by the first bytes, so a renamed program is not accepted. */
    static String kindOf(String name, byte[] b) {
        String n = name.toLowerCase(Locale.ROOT);
        boolean zip = b.length > 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
        if (n.endsWith(".pdf") && b.length > 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if (n.endsWith(".docx") && zip) return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        if (n.endsWith(".xlsx") && zip) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if ((n.endsWith(".csv") || n.endsWith(".txt") || n.endsWith(".md")) && utf8(b) != null) return n.endsWith(".csv") ? "text/csv" : "text/plain";
        if ((n.endsWith(".jpg") || n.endsWith(".jpeg")) && b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (n.endsWith(".png") && b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (n.endsWith(".webp") && b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    static String extract(String type, byte[] bytes) throws IOException {
        switch (type) {
            case "application/pdf" -> {
                try (PDDocument pdf = Loader.loadPDF(bytes)) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setEndPage(Math.min(pdf.getNumberOfPages(), MAX_PDF_PAGES));
                    return stripper.getText(pdf);
                }
            }
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes));
                     XWPFWordExtractor words = new XWPFWordExtractor(doc)) {
                    return words.getText();
                }
            }
            case "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> {
                try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                    DataFormatter format = new DataFormatter(Locale.ENGLISH);
                    StringBuilder out = new StringBuilder();
                    for (int s = 0; s < Math.min(book.getNumberOfSheets(), MAX_SHEETS); s++) {
                        Sheet sheet = book.getSheetAt(s);
                        out.append("Sheet: ").append(sheet.getSheetName()).append('\n');
                        int rows = 0;
                        for (Row row : sheet) {
                            if (++rows > MAX_SHEET_ROWS) { out.append("[more rows not shown]\n"); break; }
                            List<String> cells = new ArrayList<>();
                            for (Cell cell : row) cells.add(format.formatCellValue(cell).replace('\n', ' '));
                            if (cells.stream().anyMatch(c -> !c.isBlank())) out.append(String.join(" | ", cells)).append('\n');
                            if (out.length() > MAX_TEXT_CHARS * 2) break;
                        }
                        out.append('\n');
                    }
                    return out.toString();
                }
            }
            default -> {
                String text = utf8(bytes);
                if (text == null) throw new IOException("Not UTF-8 text");
                return text;
            }
        }
    }

    private static String utf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes, 0, Math.min(bytes.length, 2_000_000))).toString();
        } catch (CharacterCodingException notText) {
            return null;
        }
    }

    private void scan(byte[] bytes) {
        try {
            String verdict = AttachmentScanClient.scan(bytes, scanHost, scanPort, 20 * 1024 * 1024, 60_000);
            if (!"OK".equals(verdict)) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "This file was rejected by the virus scanner.");
        } catch (IOException unavailable) {
            if (scanRequired) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The virus scanner is not available right now, so files cannot be attached. Please try again later.");
        }
    }

    private synchronized void limitRate(String owner) {
        Deque<Instant> times = recent.computeIfAbsent(owner, k -> new ArrayDeque<>());
        Instant hourAgo = Instant.now().minus(Duration.ofHours(1));
        while (!times.isEmpty() && times.peekFirst().isBefore(hourAgo)) times.pollFirst();
        if (times.size() >= UPLOADS_PER_HOUR) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many files attached in the last hour. Please try later.");
        times.addLast(Instant.now());
    }

    private void purge() {
        Instant now = Instant.now();
        held.values().removeIf(a -> a.expiresAt().isBefore(now));
    }

    private String newId() {
        byte[] b = new byte[18]; random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    static String owner() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || "anonymousUser".equals(auth.getName()))
            throw new AccessDeniedException("Authentication required");
        return auth.getName();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
