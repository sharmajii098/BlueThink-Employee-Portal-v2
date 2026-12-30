package EmployeeManagementSystem.service.feed;

import EmployeeManagementSystem.entity.Employee;
import EmployeeManagementSystem.entity.RegisterEmployee;
import EmployeeManagementSystem.entity.feed.FeedPost;
import EmployeeManagementSystem.repository.EmployeeRepository;
import EmployeeManagementSystem.repository.RegisterEmployeeRepository;
import EmployeeManagementSystem.repository.feed.FeedPostRepository;
import EmployeeManagementSystem.service.EmployeeMilestoneService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Adds one BlueThink post per birthday, work anniversary and new joiner each day. It runs just
 * after midnight and again on the first feed visit of the day, in case the server was down.
 * Uses the same dates as the existing Celebrations panel, so both always agree.
 */
@Service
public class FeedCelebrationService {
    private static final Logger log = LoggerFactory.getLogger(FeedCelebrationService.class);
    private final EmployeeMilestoneService milestones;
    private final EmployeeRepository employees;
    private final RegisterEmployeeRepository users;
    private final FeedPostRepository posts;
    private final TransactionTemplate read;
    private final TransactionTemplate insert;
    private final AtomicReference<LocalDate> lastRun = new AtomicReference<>();
    private final AtomicLong lastAttempt = new AtomicLong();

    public FeedCelebrationService(EmployeeMilestoneService milestones, EmployeeRepository employees, RegisterEmployeeRepository users,
                                  FeedPostRepository posts, PlatformTransactionManager transactions) {
        this.milestones = milestones;
        this.employees = employees;
        this.users = users;
        this.posts = posts;
        this.read = new TransactionTemplate(transactions);
        this.read.setReadOnly(true);
        // Each post is added in its own transaction, so a duplicate from a parallel run is simply skipped.
        this.insert = new TransactionTemplate(transactions);
        this.insert.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Scheduled(cron = "0 6 0 * * *")
    public void midnight() { lastAttempt.set(0); ensureToday(); }

    /** Safe to call often: after the first successful run of a day it returns at once. */
    public void ensureToday() {
        LocalDate today = LocalDate.now();
        if (today.equals(lastRun.get())) return;
        long now = System.currentTimeMillis();
        long last = lastAttempt.get();
        if (now - last < 600_000L || !lastAttempt.compareAndSet(last, now)) return;
        try {
            read.executeWithoutResult(status -> addToday(today));
            lastRun.set(today);
        } catch (RuntimeException e) {
            log.warn("Company Feed celebrations were not added yet: {}", e.getClass().getSimpleName());
        }
    }

    private void addToday(LocalDate today) {
        for (Map<String, Object> m : milestones.upcoming(1)) {
            if (((Number) m.getOrDefault("daysUntil", 1)).intValue() != 0) continue;
            String type = String.valueOf(m.get("type"));
            String userId = m.get("userId") == null ? null : String.valueOf(m.get("userId"));
            String name = String.valueOf(m.getOrDefault("employeeName", "Employee"));
            Integer years = m.get("yearsCompleted") instanceof Number n ? n.intValue() : null;
            String key = type + ":" + (userId == null ? "employee-" + m.get("employeeId") : userId) + ":" + today;
            String detail = detail(userId, m.get("department") == null ? null : String.valueOf(m.get("department")));
            if ("BIRTHDAY".equals(type)) add(key, type, userId, name, detail, null, "Wishing you a wonderful year ahead, " + first(name) + "! Everyone, drop your wishes below.");
            else if ("WORK_ANNIVERSARY".equals(type) && years != null)
                add(key, type, userId, name, detail, years, years + (years == 1 ? " year" : " years") + " with BlueThink. Thank you for everything, " + first(name) + "!");
        }
        for (Employee e : employees.findAllActiveEmployees()) {
            if (!today.equals(e.getJoiningDate())) continue;
            RegisterEmployee account = e.getRegisterEmployee();
            String userId = account != null ? account.getUserId() : e.getEmployeeProfile() != null ? e.getEmployeeProfile().getUserId() : null;
            String name = e.getFullName() == null || e.getFullName().isBlank()
                    ? ((e.getFirstName() == null ? "" : e.getFirstName()) + " " + (e.getLastName() == null ? "" : e.getLastName())).trim()
                    : e.getFullName().trim();
            if (name.isBlank()) name = "our new colleague";
            String department = e.getDepartment() != null ? e.getDepartment().getDepartmentName() : null;
            String key = "NEW_JOINER:" + (userId == null ? "employee-" + e.getId() : userId) + ":" + today;
            add(key, "NEW_JOINER", userId, name, detail(userId, department), null,
                    "Please give " + first(name) + " a warm welcome" + (department == null ? "" : " to the " + department + " team") + "!");
        }
    }

    private void add(String key, String type, String userId, String name, String detail, Integer years, String body) {
        if (posts.existsByCelebrationKey(key)) return;
        try {
            insert.executeWithoutResult(status -> {
                FeedPost post = new FeedPost(null, "CELEBRATION", body);
                post.setCelebration(type, userId, name.length() > 160 ? name.substring(0, 160) : name, detail, years, key);
                posts.saveAndFlush(post);
            });
        } catch (DataIntegrityViolationException alreadyAdded) {
            log.debug("Celebration post {} already exists", key);
        }
    }

    private String detail(String userId, String department) {
        String designation = null;
        if (userId != null) {
            RegisterEmployee account = users.findByUserId(userId);
            if (account != null && account.getDesignation() != null && !account.getDesignation().isBlank()) designation = account.getDesignation().trim();
        }
        String d = designation == null ? (department == null ? null : department) : department == null ? designation : designation + " · " + department;
        return d == null ? null : d.length() > 240 ? d.substring(0, 240) : d;
    }

    private static String first(String name) {
        String n = name == null ? "" : name.trim();
        int space = n.indexOf(' ');
        return space > 0 ? n.substring(0, space) : n;
    }
}
