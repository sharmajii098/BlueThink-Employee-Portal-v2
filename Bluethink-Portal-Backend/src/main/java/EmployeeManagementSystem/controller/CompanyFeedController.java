package EmployeeManagementSystem.controller;

import EmployeeManagementSystem.entity.feed.FeedMedia;
import EmployeeManagementSystem.service.feed.FeedCelebrationService;
import EmployeeManagementSystem.service.feed.FeedMediaStore;
import EmployeeManagementSystem.service.feed.FeedService;
import EmployeeManagementSystem.service.feed.FeedStoryService;
import EmployeeManagementSystem.service.feed.FeedService.Actor;
import EmployeeManagementSystem.service.feed.FeedViews.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Company Feed: posts, photos, videos, polls, likes, comments, shares and HR moderation. */
@RestController
@RequestMapping("/api/feed")
public class CompanyFeedController {
    private final FeedService feed;
    private final FeedCelebrationService celebrations;
    private final FeedMediaStore store;
    private final FeedStoryService stories;

    public CompanyFeedController(FeedService feed, FeedCelebrationService celebrations, FeedMediaStore store, FeedStoryService stories) {
        this.feed = feed;
        this.stories = stories;
        this.celebrations = celebrations;
        this.store = store;
    }

    public record TextRequest(String body, Long parentId) { }
    public record ReactionRequest(String reaction) { }
    public record StoryRequest(Long mediaId, String caption) { }
    public record NoteRequest(String note) { }
    public record ReasonRequest(String reason) { }
    public record VoteRequest(Long optionId) { }
    public record ResolveRequest(String action) { }

    @GetMapping("/config")
    public ConfigView config() { return feed.config(actor()); }

    @GetMapping("/posts")
    public PageView posts(@RequestParam(defaultValue = "ALL") String filter,
                          @RequestParam(required = false) Long before,
                          @RequestParam(defaultValue = "10") int limit,
                          @RequestParam(required = false) String tag,
                          @RequestParam(required = false) String author) {
        celebrations.ensureToday();
        return feed.page(actor(), filter, before, limit, tag, author);
    }

    @GetMapping("/posts/{id}")
    public PostView post(@PathVariable Long id) { return feed.one(actor(), id); }

    @PostMapping("/posts")
    public ResponseEntity<PostView> create(@RequestBody FeedService.CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(feed.create(actor(), request));
    }

    @DeleteMapping("/posts/{id}")
    public Map<String, Object> delete(@PathVariable Long id) { feed.delete(actor(), id); return Map.of("deleted", true); }

    @PostMapping("/posts/{id}/like")
    public Map<String, Object> like(@PathVariable Long id, @RequestBody(required = false) ReactionRequest request) {
        return feed.like(actor(), id, request == null ? null : request.reaction());
    }

    @DeleteMapping("/posts/{id}/like")
    public Map<String, Object> unlike(@PathVariable Long id) { return feed.unlike(actor(), id); }

    @GetMapping("/posts/{id}/comments")
    public List<CommentView> comments(@PathVariable Long id) { return feed.comments(actor(), id); }

    @PostMapping("/posts/{id}/comments")
    public ResponseEntity<CommentView> comment(@PathVariable Long id, @RequestBody TextRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(feed.comment(actor(), id, request == null ? null : request.body(), request == null ? null : request.parentId()));
    }

    @PostMapping("/comments/{id}/like")
    public Map<String, Object> likeComment(@PathVariable Long id) { return feed.likeComment(actor(), id); }

    @DeleteMapping("/comments/{id}/like")
    public Map<String, Object> unlikeComment(@PathVariable Long id) { return feed.unlikeComment(actor(), id); }

    @PostMapping("/posts/{id}/save")
    public Map<String, Object> save(@PathVariable Long id) { return feed.save(actor(), id); }

    @DeleteMapping("/posts/{id}/save")
    public Map<String, Object> unsave(@PathVariable Long id) { return feed.unsave(actor(), id); }

    @GetMapping("/people")
    public List<AuthorView> people(@RequestParam(defaultValue = "") String q) { return feed.people(actor(), q); }

    @GetMapping("/people/{username}")
    public ProfileView profile(@PathVariable String username) { return feed.profile(actor(), username); }

    @GetMapping("/tags")
    public List<TagView> tags() { return feed.popularTags(actor()); }

    @GetMapping("/stories")
    public List<StoryGroupView> stories() { return stories.active(actor()); }

    @PostMapping("/stories")
    public ResponseEntity<StoryItemView> addStory(@RequestBody StoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(stories.create(actor(), request == null ? null : request.mediaId(), request == null ? null : request.caption()));
    }

    @PostMapping("/stories/{id}/view")
    public Map<String, Object> viewStory(@PathVariable Long id) { return stories.view(actor(), id); }

    @GetMapping("/stories/{id}/viewers")
    public List<StoryViewerView> storyViewers(@PathVariable Long id) { return stories.viewers(actor(), id); }

    @DeleteMapping("/stories/{id}")
    public Map<String, Object> deleteStory(@PathVariable Long id) { stories.delete(actor(), id); return Map.of("deleted", true); }

    @DeleteMapping("/comments/{id}")
    public Map<String, Object> deleteComment(@PathVariable Long id) { feed.deleteComment(actor(), id); return Map.of("deleted", true); }

    @PostMapping("/posts/{id}/vote")
    public PostView vote(@PathVariable Long id, @RequestBody VoteRequest request) {
        return feed.vote(actor(), id, request == null ? null : request.optionId());
    }

    @PostMapping("/posts/{id}/share")
    public ResponseEntity<PostView> share(@PathVariable Long id, @RequestBody(required = false) NoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(feed.share(actor(), id, request == null ? null : request.note()));
    }

    @PostMapping("/posts/{id}/report")
    public Map<String, Object> report(@PathVariable Long id, @RequestBody ReasonRequest request) {
        return feed.report(actor(), id, request == null ? null : request.reason());
    }

    @PostMapping("/posts/{id}/hide")
    public Map<String, Object> hide(@PathVariable Long id, @RequestBody ReasonRequest request) {
        feed.hide(actor(), id, request == null ? null : request.reason());
        return Map.of("hidden", true);
    }

    @PostMapping("/posts/{id}/unhide")
    public Map<String, Object> unhide(@PathVariable Long id) { feed.unhide(actor(), id); return Map.of("hidden", false); }

    @GetMapping("/reports")
    public ModerationView reports() { return feed.moderation(actor()); }

    @PostMapping("/reports/{id}/resolve")
    public Map<String, Object> resolve(@PathVariable Long id, @RequestBody ResolveRequest request) {
        feed.resolve(actor(), id, request == null ? null : request.action());
        return Map.of("resolved", true);
    }

    @GetMapping("/highlights")
    public List<PostView> highlights() { return feed.highlights(actor()); }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadView> upload(@RequestPart("file") MultipartFile file,
                                             @RequestPart(value = "poster", required = false) MultipartFile poster) throws IOException {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a photo or a video.");
        byte[] posterBytes = poster == null || poster.isEmpty() || poster.getSize() > 1024 * 1024 ? null : poster.getBytes();
        UploadView saved = feed.upload(actor(), new FeedMediaStore.Upload(file.getBytes(), file.getOriginalFilename(), posterBytes));
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/media/{id}")
    public ResponseEntity<FileSystemResource> media(@PathVariable Long id) { return serve(id, false); }

    @GetMapping("/media/{id}/poster")
    public ResponseEntity<FileSystemResource> poster(@PathVariable Long id) { return serve(id, true); }

    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 600_000L)
    public void cleanup() { feed.cleanupUnattached(); }

    /** Ended stories disappear within 10 minutes, with their files. */
    @Scheduled(fixedDelay = 600_000L, initialDelay = 300_000L)
    public void cleanupStories() { stories.cleanupExpired(); }

    private ResponseEntity<FileSystemResource> serve(Long id, boolean poster) {
        FeedMedia m = feed.viewableMedia(actor(), id);
        String type = poster ? "image/jpeg" : m.getContentType();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(type))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400")
                .body(new FileSystemResource(store.file(m, poster)));
    }

    private static Actor actor() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || a.getName() == null || a.getName().isBlank() || "anonymousUser".equals(a.getName()))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        String role = a.getAuthorities().stream().map(x -> x.getAuthority().replace("ROLE_", "").toUpperCase(Locale.ROOT))
                .filter(Set.of("ADMIN", "HR", "MANAGER", "EMPLOYEE")::contains).findFirst().orElse("EMPLOYEE");
        return new Actor(a.getName(), role);
    }
}
