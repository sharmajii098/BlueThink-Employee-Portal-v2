package EmployeeManagementSystem.service.feed;

import EmployeeManagementSystem.entity.feed.FeedMedia;
import EmployeeManagementSystem.entity.feed.FeedStory;
import EmployeeManagementSystem.entity.feed.FeedStoryView;
import EmployeeManagementSystem.repository.DepartmentRepository;
import EmployeeManagementSystem.repository.RegisterEmployeeRepository;
import EmployeeManagementSystem.repository.feed.FeedMediaRepository;
import EmployeeManagementSystem.repository.feed.FeedStoryRepository;
import EmployeeManagementSystem.repository.feed.FeedStoryViewRepository;
import EmployeeManagementSystem.service.feed.FeedService.Actor;
import EmployeeManagementSystem.service.feed.FeedViews.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Photo and video stories that everyone in the company can see for 24 hours. */
@Service
public class FeedStoryService {
    private static final Logger log = LoggerFactory.getLogger(FeedStoryService.class);
    public static final Duration LIFETIME = Duration.ofHours(24);
    public static final int MAX_PER_DAY = 20;

    private final FeedStoryRepository stories;
    private final FeedStoryViewRepository views;
    private final FeedMediaRepository media;
    private final FeedMediaStore store;
    private final RegisterEmployeeRepository users;
    private final DepartmentRepository departments;

    public FeedStoryService(FeedStoryRepository stories, FeedStoryViewRepository views, FeedMediaRepository media,
                            FeedMediaStore store, RegisterEmployeeRepository users, DepartmentRepository departments) {
        this.stories = stories; this.views = views; this.media = media; this.store = store;
        this.users = users; this.departments = departments;
    }

    /** Everyone's live stories, grouped by person: mine first, then people with stories I have not seen. */
    @Transactional(readOnly = true)
    public List<StoryGroupView> active(Actor me) {
        Instant now = Instant.now();
        List<FeedStory> live = stories.active(now, PageRequest.of(0, 500));
        if (live.isEmpty()) return List.of();
        List<Long> ids = live.stream().map(FeedStory::getId).toList();
        Set<Long> seen = new HashSet<>(views.seenBy(ids, me.userId()));
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] r : views.counts(ids)) counts.put(((Number) r[0]).longValue(), ((Number) r[1]).longValue());
        Map<Long, FeedMedia> files = media.findAllById(live.stream().map(FeedStory::getMediaId).toList()).stream()
                .collect(Collectors.toMap(FeedMedia::getId, m -> m));
        FeedPeople people = new FeedPeople(users, departments);
        Map<String, List<StoryItemView>> byAuthor = new LinkedHashMap<>();
        for (FeedStory s : live) {
            FeedMedia m = files.get(s.getMediaId());
            if (m == null || !store.servable(m.getScanStatus())) continue;
            boolean mine = me.userId().equals(s.getAuthorUserId());
            byAuthor.computeIfAbsent(s.getAuthorUserId(), k -> new ArrayList<>()).add(new StoryItemView(
                    s.getId(), m.getId(), m.getKind(), m.getPosterStorageName() != null, m.getDurationSeconds(), s.getCaption(),
                    s.getCreatedAt(), s.getExpiresAt(), mine || seen.contains(s.getId()),
                    mine || me.moderator() ? counts.getOrDefault(s.getId(), 0L) : null, mine || me.moderator()));
        }
        List<StoryGroupView> groups = new ArrayList<>();
        byAuthor.forEach((author, items) -> groups.add(new StoryGroupView(people.author(author), items,
                items.stream().allMatch(StoryItemView::seen), me.userId().equals(author))));
        groups.sort(Comparator.comparing((StoryGroupView g) -> !g.mine())
                .thenComparing(StoryGroupView::allSeen)
                .thenComparing(g -> g.stories().get(g.stories().size() - 1).createdAt(), Comparator.reverseOrder()));
        return groups;
    }

    @Transactional
    public StoryItemView create(Actor me, Long mediaId, String caption) {
        if (mediaId == null) throw bad("Add a photo or a video for your story.");
        if (stories.countByAuthorUserIdAndCreatedAtAfter(me.userId(), Instant.now().minus(LIFETIME)) >= MAX_PER_DAY)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You can add up to " + MAX_PER_DAY + " stories a day.");
        FeedMedia m = media.findById(mediaId).orElseThrow(() -> bad("The photo or video is no longer available. Please add it again."));
        if (!m.getUploadedBy().equals(me.userId()) || m.getPostId() != null || stories.existsByMediaId(m.getId()))
            throw bad("The photo or video is no longer available. Please add it again.");
        FeedStory s = stories.saveAndFlush(new FeedStory(me.userId(), m.getId(), FeedService.clean(caption, 200), Instant.now().plus(LIFETIME)));
        return new StoryItemView(s.getId(), m.getId(), m.getKind(), m.getPosterStorageName() != null, m.getDurationSeconds(),
                s.getCaption(), s.getCreatedAt(), s.getExpiresAt(), true, 0L, true);
    }

    /** Not transactional on purpose: a parallel duplicate view is ignored. */
    public Map<String, Object> view(Actor me, Long id) {
        FeedStory s = live(id);
        if (!me.userId().equals(s.getAuthorUserId()) && !views.existsByStoryIdAndViewerUserId(s.getId(), me.userId())) {
            try { views.saveAndFlush(new FeedStoryView(s.getId(), me.userId())); }
            catch (DataIntegrityViolationException already) { log.debug("Duplicate story view ignored for {}", id); }
        }
        return Map.of("seen", true);
    }

    /** Who saw the story. Only its author, HR and Admin can see this. */
    @Transactional(readOnly = true)
    public List<StoryViewerView> viewers(Actor me, Long id) {
        FeedStory s = live(id);
        if (!me.userId().equals(s.getAuthorUserId()) && !me.moderator())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the person who added this story can see who viewed it.");
        FeedPeople people = new FeedPeople(users, departments);
        return views.findByStoryIdOrderByViewedAtDesc(s.getId()).stream()
                .map(v -> new StoryViewerView(people.author(v.getViewerUserId()), v.getViewedAt())).toList();
    }

    @Transactional
    public void delete(Actor me, Long id) {
        FeedStory s = stories.findById(id).orElseThrow(this::notFound);
        if (!me.userId().equals(s.getAuthorUserId()) && !me.moderator())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author, HR or Admin can delete this story.");
        remove(s);
    }

    /** Removes stories that ended, with their files and the list of who saw them. */
    @Transactional
    public int cleanupExpired() {
        List<FeedStory> ended = stories.findTop200ByExpiresAtBefore(Instant.now());
        ended.forEach(this::remove);
        return ended.size();
    }

    private void remove(FeedStory s) {
        views.deleteForStory(s.getId());
        stories.delete(s);
        media.findById(s.getMediaId()).ifPresent(m -> {
            media.delete(m);
            afterCommit(() -> store.deleteFiles(m));
        });
    }

    private FeedStory live(Long id) {
        FeedStory s = id == null ? null : stories.findById(id).orElse(null);
        if (s == null || !s.getExpiresAt().isAfter(Instant.now())) throw notFound();
        return s;
    }

    private static void afterCommit(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { work.run(); }
            });
        } else {
            work.run();
        }
    }

    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "This story has ended."); }

    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
