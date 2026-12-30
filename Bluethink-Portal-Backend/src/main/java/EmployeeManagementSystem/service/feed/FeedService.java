package EmployeeManagementSystem.service.feed;

import EmployeeManagementSystem.entity.RegisterEmployee;
import EmployeeManagementSystem.entity.feed.*;
import EmployeeManagementSystem.repository.DepartmentRepository;
import EmployeeManagementSystem.repository.RegisterEmployeeRepository;
import EmployeeManagementSystem.repository.feed.*;
import EmployeeManagementSystem.service.NotificationService;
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

/**
 * Company Feed rules: who may see, post, like, comment, vote, share, report and moderate.
 * Every check runs here on the server; the page only hides buttons for convenience.
 */
@Service
public class FeedService {
    private static final Logger log = LoggerFactory.getLogger(FeedService.class);
    public static final int MAX_BODY = 3000;
    public static final int MAX_COMMENT = 1000;
    public static final Set<Integer> POLL_DAYS = Set.of(1, 3, 7);

    private final FeedPostRepository posts;
    private final FeedMediaRepository media;
    private final FeedLikeRepository likes;
    private final FeedCommentRepository comments;
    private final FeedPollOptionRepository options;
    private final FeedPollVoteRepository votes;
    private final FeedReportRepository reports;
    private final RegisterEmployeeRepository users;
    private final DepartmentRepository departments;
    private final NotificationService notifications;
    private final FeedMediaStore store;

    public FeedService(FeedPostRepository posts, FeedMediaRepository media, FeedLikeRepository likes,
                       FeedCommentRepository comments, FeedPollOptionRepository options, FeedPollVoteRepository votes,
                       FeedReportRepository reports, RegisterEmployeeRepository users, DepartmentRepository departments,
                       NotificationService notifications, FeedMediaStore store) {
        this.posts = posts; this.media = media; this.likes = likes; this.comments = comments; this.options = options;
        this.votes = votes; this.reports = reports; this.users = users; this.departments = departments;
        this.notifications = notifications; this.store = store;
    }

    public record Actor(String userId, String role) {
        public boolean moderator() { return "HR".equals(role) || "ADMIN".equals(role); }
    }

    public record CreateRequest(String body, List<Long> mediaIds, List<String> pollOptions, Integer pollDays) { }

    /* ------------------------------------------------------------------ reading */

    @Transactional(readOnly = true)
    public PageView page(Actor me, String filter, Long before, int limit) {
        int size = Math.max(1, Math.min(30, limit));
        long cursor = before == null || before <= 0 ? Long.MAX_VALUE : before;
        PageRequest page = PageRequest.of(0, size + 1);
        String f = filter == null ? "ALL" : filter.trim().toUpperCase(Locale.ROOT);
        List<FeedPost> found = switch (f) {
            case "MEDIA" -> posts.visibleWithMediaBefore(cursor, page);
            case "POLLS" -> posts.visibleKindBefore("POLL", cursor, page);
            case "CELEBRATIONS" -> posts.visibleKindBefore("CELEBRATION", cursor, page);
            case "ALL" -> posts.visibleBefore(cursor, page);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown feed filter");
        };
        boolean more = found.size() > size;
        List<FeedPost> shown = more ? found.subList(0, size) : found;
        Long next = more ? shown.get(shown.size() - 1).getId() : null;
        return new PageView(views(me, shown, true), next);
    }

    @Transactional(readOnly = true)
    public PostView one(Actor me, Long id) {
        FeedPost post = posts.findById(id).orElseThrow(this::notFound);
        if (!canSee(me, post)) throw notFound();
        return views(me, List.of(post), true).get(0);
    }

    @Transactional(readOnly = true)
    public List<PostView> highlights(Actor me) {
        List<Object[]> top = posts.mostLikedSince(Instant.now().minus(Duration.ofDays(7)), PageRequest.of(0, 3));
        List<Long> ids = top.stream().map(r -> ((Number) r[0]).longValue()).toList();
        Map<Long, FeedPost> byId = posts.findAllById(ids).stream().collect(Collectors.toMap(FeedPost::getId, p -> p));
        List<FeedPost> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        return views(me, ordered, false);
    }

    @Transactional(readOnly = true)
    public List<CommentView> comments(Actor me, Long postId) {
        FeedPost post = visiblePost(me, postId);
        FeedPeople people = people();
        return comments.findByPostIdAndDeletedFalseOrderByIdAsc(post.getId(), PageRequest.of(0, 500)).stream()
                .map(c -> commentView(me, c, people)).toList();
    }

    @Transactional(readOnly = true)
    public ConfigView config(Actor me) {
        return new ConfigView(FeedMediaStore.MAX_IMAGES, store.maxImageBytes(), store.maxVideoBytes(), store.maxVideoSeconds(),
                MAX_BODY, me.moderator() ? reports.countByStatus("OPEN") : 0);
    }

    /* ------------------------------------------------------------------ writing */

    @Transactional
    public PostView create(Actor me, CreateRequest request) {
        if (request == null) throw bad("Write something or add photos.");
        String body = clean(request.body(), MAX_BODY);
        List<Long> mediaIds = request.mediaIds() == null ? List.of() : request.mediaIds().stream().filter(Objects::nonNull).distinct().toList();
        List<String> pollOptions = request.pollOptions() == null ? List.of()
                : request.pollOptions().stream().map(o -> clean(o, 80)).filter(o -> !o.isEmpty()).toList();
        boolean poll = request.pollOptions() != null;
        if (posts.countByAuthorUserIdAndCreatedAtAfter(me.userId(), Instant.now().minus(Duration.ofMinutes(10))) >= 10)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have posted a lot in the last few minutes. Please wait a little and try again.");
        if (mediaIds.size() > FeedMediaStore.MAX_IMAGES) throw bad("A post can have up to " + FeedMediaStore.MAX_IMAGES + " photos.");
        if (poll && !mediaIds.isEmpty()) throw bad("A poll cannot have photos or a video.");
        if (poll) {
            if (body.isEmpty()) throw bad("Write the poll question.");
            if (pollOptions.size() < 2 || pollOptions.size() > 4) throw bad("A poll needs 2 to 4 options.");
            if (pollOptions.stream().map(o -> o.toLowerCase(Locale.ROOT)).distinct().count() != pollOptions.size()) throw bad("Each poll option must be different.");
            if (request.pollDays() == null || !POLL_DAYS.contains(request.pollDays())) throw bad("A poll can run for 1, 3 or 7 days.");
        }
        List<FeedMedia> attached = new ArrayList<>();
        if (!mediaIds.isEmpty()) {
            Map<Long, FeedMedia> found = media.findAllById(mediaIds).stream().collect(Collectors.toMap(FeedMedia::getId, m -> m));
            for (Long id : mediaIds) {
                FeedMedia m = found.get(id);
                if (m == null || !m.getUploadedBy().equals(me.userId()) || m.getPostId() != null)
                    throw bad("One of the photos is no longer available. Please add it again.");
                attached.add(m);
            }
            long videos = attached.stream().filter(m -> "VIDEO".equals(m.getKind())).count();
            if (videos > 1 || (videos == 1 && attached.size() > 1)) throw bad("A post can have photos or one video, not both.");
        }
        if (body.isEmpty() && attached.isEmpty()) throw bad("Write something or add photos.");
        String kind = poll ? "POLL" : attached.isEmpty() ? "TEXT" : "MEDIA";
        FeedPost post = new FeedPost(me.userId(), kind, body);
        if (poll) post.setPollClosesAt(Instant.now().plus(Duration.ofDays(request.pollDays())));
        post = posts.saveAndFlush(post);
        for (int i = 0; i < attached.size(); i++) attached.get(i).attach(post.getId(), i);
        media.saveAll(attached);
        for (int i = 0; i < pollOptions.size(); i++) options.save(new FeedPollOption(post.getId(), pollOptions.get(i), i));
        return views(me, List.of(post), true).get(0);
    }

    @Transactional
    public PostView share(Actor me, Long id, String note) {
        FeedPost target = visiblePost(me, id);
        if ("SHARE".equals(target.getKind()) && target.getSharedPostId() != null) target = visiblePost(me, target.getSharedPostId());
        if (posts.countByAuthorUserIdAndCreatedAtAfter(me.userId(), Instant.now().minus(Duration.ofMinutes(10))) >= 10)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have posted a lot in the last few minutes. Please wait a little and try again.");
        FeedPost share = new FeedPost(me.userId(), "SHARE", clean(note, 500));
        share.setSharedPostId(target.getId());
        share = posts.saveAndFlush(share);
        return views(me, List.of(share), true).get(0);
    }

    @Transactional
    public void delete(Actor me, Long id) {
        FeedPost post = posts.findById(id).orElseThrow(this::notFound);
        if (post.getDeletedAt() != null) return;
        boolean owner = me.userId().equals(post.getAuthorUserId());
        if (!owner && !me.moderator()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author, HR or Admin can delete this post.");
        post.markDeleted(me.userId());
        posts.save(post);
        List<FeedMedia> files = media.findByPostId(post.getId());
        media.deleteAll(files);
        likes.deleteForPost(post.getId());
        for (FeedReport r : reports.findByPostIdAndStatus(post.getId(), "OPEN")) { r.resolve(me.userId(), "DELETED"); reports.save(r); }
        afterCommit(() -> files.forEach(store::deleteFiles));
        String author = post.getAuthorUserId();
        if (!owner && author != null) afterCommit(() -> notify(author, "HR removed your Company Feed post."));
    }

    /** Not transactional on purpose: a parallel duplicate like is ignored instead of failing. */
    public Map<String, Object> like(Actor me, Long id) {
        FeedPost post = visiblePost(me, id);
        if (!likes.existsByPostIdAndUserId(post.getId(), me.userId())) {
            try { likes.saveAndFlush(new FeedLike(post.getId(), me.userId())); }
            catch (DataIntegrityViolationException alreadyLiked) { log.debug("Duplicate like ignored for post {}", id); }
        }
        return Map.of("liked", true);
    }

    @Transactional
    public Map<String, Object> unlike(Actor me, Long id) {
        FeedPost post = visiblePost(me, id);
        likes.deleteLike(post.getId(), me.userId());
        return Map.of("liked", false);
    }

    @Transactional
    public CommentView comment(Actor me, Long id, String text) {
        FeedPost post = visiblePost(me, id);
        String body = clean(text, MAX_COMMENT);
        if (body.isEmpty()) throw bad("Write a comment first.");
        if (comments.countByAuthorUserIdAndCreatedAtAfter(me.userId(), Instant.now().minus(Duration.ofMinutes(10))) >= 40)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have commented a lot in the last few minutes. Please wait a little.");
        FeedComment saved = comments.save(new FeedComment(post.getId(), me.userId(), body));
        FeedPeople people = people();
        String author = post.getAuthorUserId();
        if (author != null && !author.equals(me.userId())) {
            String message = people.name(me.userId()) + " commented on your Company Feed post.";
            afterCommit(() -> notify(author, message));
        }
        return commentView(me, saved, people);
    }

    @Transactional
    public void deleteComment(Actor me, Long commentId) {
        FeedComment c = comments.findById(commentId).orElseThrow(this::notFound);
        if (c.isDeleted()) return;
        if (!me.userId().equals(c.getAuthorUserId()) && !me.moderator())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author, HR or Admin can delete this comment.");
        c.markDeleted();
        comments.save(c);
    }

    /** Not transactional on purpose: the unique key turns a parallel second vote into a clear message. */
    public PostView vote(Actor me, Long id, Long optionId) {
        FeedPost post = visiblePost(me, id);
        if (!"POLL".equals(post.getKind())) throw bad("This post is not a poll.");
        if (post.getPollClosesAt() != null && Instant.now().isAfter(post.getPollClosesAt())) throw bad("This poll has closed.");
        FeedPollOption option = optionId == null ? null : options.findById(optionId).orElse(null);
        if (option == null || !option.getPostId().equals(post.getId())) throw bad("Choose one of the poll options.");
        if (votes.existsByPostIdAndUserId(post.getId(), me.userId())) throw new ResponseStatusException(HttpStatus.CONFLICT, "You have already voted in this poll.");
        try { votes.saveAndFlush(new FeedPollVote(post.getId(), option.getId(), me.userId())); }
        catch (DataIntegrityViolationException again) { throw new ResponseStatusException(HttpStatus.CONFLICT, "You have already voted in this poll."); }
        return views(me, List.of(post), true).get(0);
    }

    /** Not transactional on purpose, for the same reason as like(). */
    public Map<String, Object> report(Actor me, Long id, String reason) {
        FeedPost post = visiblePost(me, id);
        String text = clean(reason, 500);
        if (text.length() < 3) throw bad("Tell HR briefly what is wrong with this post.");
        if (me.userId().equals(post.getAuthorUserId())) throw bad("You cannot report your own post. You can delete it instead.");
        if (!reports.existsByPostIdAndReporterUserId(post.getId(), me.userId())) {
            try { reports.saveAndFlush(new FeedReport(post.getId(), me.userId(), text)); }
            catch (DataIntegrityViolationException already) { log.debug("Duplicate report ignored for post {}", id); }
        }
        return Map.of("reported", true);
    }

    @Transactional
    public void hide(Actor me, Long id, String reason) {
        requireModerator(me);
        FeedPost post = posts.findById(id).orElseThrow(this::notFound);
        if (post.getDeletedAt() != null) throw notFound();
        String text = clean(reason, 300);
        if (text.length() < 3) throw bad("Give a short reason. The author will see it.");
        post.hide(me.userId(), text);
        posts.save(post);
        for (FeedReport r : reports.findByPostIdAndStatus(post.getId(), "OPEN")) { r.resolve(me.userId(), "HIDDEN"); reports.save(r); }
        String author = post.getAuthorUserId();
        if (author != null) afterCommit(() -> notify(author, "HR hid your Company Feed post. Reason: " + text));
    }

    @Transactional
    public void unhide(Actor me, Long id) {
        requireModerator(me);
        FeedPost post = posts.findById(id).orElseThrow(this::notFound);
        if (post.getDeletedAt() != null) throw notFound();
        post.unhide();
        posts.save(post);
    }

    @Transactional(readOnly = true)
    public ModerationView moderation(Actor me) {
        requireModerator(me);
        FeedPeople people = people();
        List<FeedReport> open = reports.findByStatusOrderByIdDesc("OPEN", PageRequest.of(0, 100));
        Map<Long, FeedPost> reported = posts.findAllById(open.stream().map(FeedReport::getPostId).distinct().toList())
                .stream().collect(Collectors.toMap(FeedPost::getId, p -> p));
        Map<Long, PostView> views = views(me, new ArrayList<>(reported.values()), false).stream()
                .collect(Collectors.toMap(PostView::id, v -> v));
        List<ReportView> openViews = new ArrayList<>();
        for (FeedReport r : open) {
            PostView v = views.get(r.getPostId());
            if (v != null) openViews.add(new ReportView(r.getId(), v, people.name(r.getReporterUserId()), r.getReason(), r.getCreatedAt()));
        }
        return new ModerationView(openViews, views(me, posts.hiddenPosts(PageRequest.of(0, 50)), false));
    }

    @Transactional
    public void resolve(Actor me, Long reportId, String action) {
        requireModerator(me);
        FeedReport report = reports.findById(reportId).orElseThrow(this::notFound);
        String a = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("DISMISS", "HIDE").contains(a)) throw bad("Choose Hide post or Dismiss.");
        if ("HIDE".equals(a)) { hide(me, report.getPostId(), "Reported: " + report.getReason()); return; }
        for (FeedReport r : reports.findByPostIdAndStatus(report.getPostId(), "OPEN")) { r.resolve(me.userId(), "DISMISSED"); reports.save(r); }
    }

    /* ------------------------------------------------------------------ media */

    @Transactional
    public UploadView upload(Actor me, FeedMediaStore.Upload upload) {
        if (media.countByUploadedByAndCreatedAtAfter(me.userId(), Instant.now().minus(Duration.ofMinutes(10))) >= 40)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have uploaded a lot in the last few minutes. Please wait a little.");
        FeedMediaStore.Stored s = store.save(upload);
        try {
            FeedMedia saved = media.saveAndFlush(new FeedMedia(me.userId(), s.kind(), s.contentType(), s.sizeBytes(), s.sha256(),
                    s.storageName(), s.posterStorageName(), s.durationSeconds(), s.scanStatus()));
            return new UploadView(saved.getId(), saved.getKind(), saved.getContentType(), saved.getDurationSeconds(), saved.getPosterStorageName() != null);
        } catch (RuntimeException failure) {
            store.deleteFiles(s.storageName(), s.posterStorageName());
            throw failure;
        }
    }

    /** Returns the media row if this person may see it. */
    @Transactional(readOnly = true)
    public FeedMedia viewableMedia(Actor me, Long mediaId) {
        FeedMedia m = media.findById(mediaId).orElseThrow(this::notFound);
        if (!store.servable(m.getScanStatus())) throw new ResponseStatusException(HttpStatus.LOCKED, "This file has not been cleared by the virus scanner.");
        if (m.getPostId() == null) {
            if (!m.getUploadedBy().equals(me.userId())) throw notFound();
            return m;
        }
        FeedPost post = posts.findById(m.getPostId()).orElseThrow(this::notFound);
        if (!canSee(me, post)) throw notFound();
        return m;
    }

    /** Removes photos and videos that were uploaded but never posted. */
    @Transactional
    public int cleanupUnattached() {
        List<FeedMedia> stale = media.findTop200ByPostIdIsNullAndCreatedAtBefore(Instant.now().minus(Duration.ofHours(24)));
        media.deleteAll(stale);
        afterCommit(() -> stale.forEach(store::deleteFiles));
        return stale.size();
    }

    /* ------------------------------------------------------------------ views */

    private List<PostView> views(Actor me, List<FeedPost> list, boolean withComments) {
        if (list.isEmpty()) return List.of();
        FeedPeople people = people();
        Set<Long> sharedIds = list.stream().map(FeedPost::getSharedPostId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, FeedPost> shared = sharedIds.isEmpty() ? Map.of()
                : posts.findAllById(sharedIds).stream().collect(Collectors.toMap(FeedPost::getId, p -> p));
        List<Long> sharedVisible = shared.values().stream().filter(p -> p.getDeletedAt() == null && !p.isHidden()).map(FeedPost::getId).toList();
        Map<Long, PostView> sharedViews = new HashMap<>();
        if (!sharedVisible.isEmpty()) {
            List<FeedPost> originals = sharedVisible.stream().map(shared::get).toList();
            Bundle originalsBundle = bundle(me, originals, false);
            for (FeedPost p : originals) sharedViews.put(p.getId(), view(me, p, originalsBundle, people, null, false));
        }
        Bundle b = bundle(me, list, withComments);
        List<PostView> out = new ArrayList<>();
        for (FeedPost p : list) {
            PostView inner = p.getSharedPostId() == null ? null : sharedViews.get(p.getSharedPostId());
            boolean gone = p.getSharedPostId() != null && inner == null;
            out.add(view(me, p, b, people, inner, gone));
        }
        return out;
    }

    private record Bundle(Map<Long, List<FeedMedia>> media, Map<Long, List<FeedPollOption>> options, Map<Long, Long> optionVotes,
                          Map<Long, Long> myVotes, Map<Long, Long> likeCounts, Set<Long> liked, Map<Long, List<String>> likers,
                          Map<Long, Long> commentCounts, Map<Long, List<FeedComment>> latest, Map<Long, Long> shareCounts,
                          Set<Long> reported) { }

    private Bundle bundle(Actor me, List<FeedPost> list, boolean withComments) {
        List<Long> ids = list.stream().map(FeedPost::getId).toList();
        Map<Long, List<FeedMedia>> mediaBy = media.findByPostIdInOrderByPositionAsc(ids).stream()
                .collect(Collectors.groupingBy(FeedMedia::getPostId, LinkedHashMap::new, Collectors.toList()));
        List<Long> pollIds = list.stream().filter(p -> "POLL".equals(p.getKind())).map(FeedPost::getId).toList();
        Map<Long, List<FeedPollOption>> optionsBy = pollIds.isEmpty() ? Map.of() : options.findByPostIdInOrderByPositionAsc(pollIds).stream()
                .collect(Collectors.groupingBy(FeedPollOption::getPostId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, Long> optionVotes = pollIds.isEmpty() ? Map.of() : counts(votes.counts(pollIds));
        Map<Long, Long> myVotes = pollIds.isEmpty() ? Map.of() : votes.findByPostIdInAndUserId(pollIds, me.userId()).stream()
                .collect(Collectors.toMap(FeedPollVote::getPostId, FeedPollVote::getOptionId, (a, c) -> a));
        Map<Long, Long> likeCounts = counts(likes.counts(ids));
        Set<Long> liked = new HashSet<>(likes.likedBy(ids, me.userId()));
        FeedPeople people = people();
        Map<Long, List<String>> likers = new HashMap<>();
        for (Long id : ids) if (likeCounts.getOrDefault(id, 0L) > 0)
            likers.put(id, likes.findTop3ByPostIdOrderByIdDesc(id).stream().map(l -> people.name(l.getUserId())).toList());
        Map<Long, Long> commentCounts = counts(comments.counts(ids));
        Map<Long, List<FeedComment>> latest = new HashMap<>();
        if (withComments) for (Long id : ids) if (commentCounts.getOrDefault(id, 0L) > 0) {
            List<FeedComment> two = new ArrayList<>(comments.findTop2ByPostIdAndDeletedFalseOrderByIdDesc(id));
            Collections.reverse(two);
            latest.put(id, two);
        }
        Map<Long, Long> shareCounts = counts(posts.shareCounts(ids));
        Set<Long> reported = reports.findByPostIdInAndReporterUserId(ids, me.userId()).stream().map(FeedReport::getPostId).collect(Collectors.toSet());
        return new Bundle(mediaBy, optionsBy, optionVotes, myVotes, likeCounts, liked, likers, commentCounts, latest, shareCounts, reported);
    }

    private PostView view(Actor me, FeedPost p, Bundle b, FeedPeople people, PostView shared, boolean sharedGone) {
        List<MediaView> mediaViews = b.media().getOrDefault(p.getId(), List.of()).stream()
                .map(m -> new MediaView(m.getId(), m.getKind(), m.getContentType(), m.getDurationSeconds(), m.getPosterStorageName() != null)).toList();
        PollView poll = null;
        if ("POLL".equals(p.getKind())) {
            List<PollOptionView> opts = b.options().getOrDefault(p.getId(), List.of()).stream()
                    .map(o -> new PollOptionView(o.getId(), o.getLabel(), b.optionVotes().getOrDefault(o.getId(), 0L))).toList();
            long total = opts.stream().mapToLong(PollOptionView::votes).sum();
            boolean closed = p.getPollClosesAt() != null && Instant.now().isAfter(p.getPollClosesAt());
            poll = new PollView(opts, b.myVotes().get(p.getId()), total, p.getPollClosesAt(), closed);
        }
        CelebrationView celebration = p.getCelebrationType() == null ? null
                : new CelebrationView(p.getCelebrationType(), p.getCelebrationName(), p.getCelebrationUserId(), p.getCelebrationYears(), null, p.getCelebrationDetail());
        List<CommentView> latest = b.latest().getOrDefault(p.getId(), List.of()).stream().map(c -> commentView(me, c, people)).toList();
        boolean owner = me.userId().equals(p.getAuthorUserId());
        return new PostView(p.getId(), p.getKind(), people.author(p.getAuthorUserId()), p.getBody(), p.getCreatedAt(),
                mediaViews, poll, celebration, shared, sharedGone,
                b.likeCounts().getOrDefault(p.getId(), 0L), b.liked().contains(p.getId()), b.likers().getOrDefault(p.getId(), List.of()),
                b.commentCounts().getOrDefault(p.getId(), 0L), b.shareCounts().getOrDefault(p.getId(), 0L), latest,
                owner || me.moderator(), me.moderator(), b.reported().contains(p.getId()),
                p.isHidden(), p.isHidden() && (owner || me.moderator()) ? p.getHiddenReason() : null);
    }

    private CommentView commentView(Actor me, FeedComment c, FeedPeople people) {
        return new CommentView(c.getId(), people.author(c.getAuthorUserId()), c.getBody(), c.getCreatedAt(),
                me.userId().equals(c.getAuthorUserId()) || me.moderator());
    }

    /* ------------------------------------------------------------------ helpers */

    private boolean canSee(Actor me, FeedPost p) {
        if (p.getDeletedAt() != null) return false;
        return !p.isHidden() || me.moderator() || me.userId().equals(p.getAuthorUserId());
    }

    private FeedPost visiblePost(Actor me, Long id) {
        if (id == null) throw notFound();
        FeedPost p = posts.findById(id).orElseThrow(this::notFound);
        if (p.getDeletedAt() != null || p.isHidden()) throw notFound();
        return p;
    }

    private void requireModerator(Actor me) {
        if (!me.moderator()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only HR or Admin can do this.");
    }

    private FeedPeople people() { return new FeedPeople(users, departments); }

    private static Map<Long, Long> counts(List<Object[]> rows) {
        Map<Long, Long> out = new HashMap<>();
        for (Object[] r : rows) if (r[0] != null) out.put(((Number) r[0]).longValue(), ((Number) r[1]).longValue());
        return out;
    }

    /** Trims, removes control characters (keeping new lines) and caps the length. */
    static String clean(String value, int max) {
        if (value == null) return "";
        String s = value.replace("\r\n", "\n").replaceAll("[\\p{Cntrl}&&[^\n\t]]", "").replaceAll("\n{4,}", "\n\n\n").trim();
        return s.length() > max ? s.substring(0, max).trim() : s;
    }

    /** Runs after the change is saved, so a notification problem never undoes the post or comment. */
    private void notify(String userId, String message) {
        try {
            RegisterEmployee user = users.findByUserId(userId);
            if (user != null && user.getEmployee() != null && user.getEmployee().getId() != null)
                notifications.createNotification(user.getEmployee().getId(), message);
        } catch (RuntimeException e) {
            log.warn("Company Feed notification was not delivered: {}", e.getClass().getSimpleName());
        }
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

    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "This post is no longer available."); }

    private static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
