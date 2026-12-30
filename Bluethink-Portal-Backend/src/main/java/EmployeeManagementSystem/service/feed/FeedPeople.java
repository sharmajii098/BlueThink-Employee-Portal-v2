package EmployeeManagementSystem.service.feed;

import EmployeeManagementSystem.entity.Department;
import EmployeeManagementSystem.entity.RegisterEmployee;
import EmployeeManagementSystem.repository.DepartmentRepository;
import EmployeeManagementSystem.repository.RegisterEmployeeRepository;
import EmployeeManagementSystem.service.feed.FeedViews.AuthorView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;
import java.util.Map;

/** Looks up names for one request. Only names, designations and departments leave this class. */
final class FeedPeople {
    private final RegisterEmployeeRepository users;
    private final DepartmentRepository departments;
    private final Map<String, AuthorView> people = new HashMap<>();
    private final Map<Long, String> departmentNames = new HashMap<>();
    private final Set<String> missing = new HashSet<>();

    FeedPeople(RegisterEmployeeRepository users, DepartmentRepository departments) {
        this.users = users;
        this.departments = departments;
    }

    AuthorView author(String userId) {
        if (userId == null || userId.isBlank()) return null;
        return people.computeIfAbsent(userId, this::load);
    }

    /** The person, or null when no account has this user id. */
    AuthorView known(String userId) {
        AuthorView a = author(userId);
        return a == null || missing.contains(userId) ? null : a;
    }

    String name(String userId) {
        AuthorView a = author(userId);
        return a == null ? "Someone" : a.name();
    }

    private AuthorView load(String userId) {
        RegisterEmployee user = users.findByUserId(userId);
        return from(user, userId);
    }

    AuthorView from(RegisterEmployee user, String userId) {
        if (user == null) { missing.add(userId); return new AuthorView(userId, "Former employee", null, null, null); }
        String name = user.getName() == null || user.getName().isBlank() ? userId : user.getName().trim();
        String role = user.getRole() == null ? "EMPLOYEE" : user.getRole().replace("ROLE_", "").toUpperCase(Locale.ROOT);
        return new AuthorView(userId, name, blankToNull(user.getDesignation()), department(user.getDepartmentId()), role);
    }

    private String department(Long id) {
        if (id == null) return null;
        return departmentNames.computeIfAbsent(id, key -> departments.findById(key)
                .map(Department::getDepartmentName).map(FeedPeople::blankToNull).orElse(null));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
