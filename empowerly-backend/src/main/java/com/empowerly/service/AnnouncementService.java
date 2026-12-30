package com.empowerly.service;

import com.empowerly.model.Announcement;
import com.empowerly.model.User;
import com.empowerly.repository.AnnouncementRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** News for the whole company or one department. It arrives through the bell, without an email. */
@Service
@RequiredArgsConstructor
public class AnnouncementService {

    static final int SHOWN = 100, TITLE = 100, TEXT = 3000;

    private final AnnouncementRepository announcements;
    private final UserRepository users;
    private final BellService bell;
    private final AuditLogService audit;

    /** The newest first. HR and admins see all of them, others see what is for everyone or their department. */
    public List<Announcement> view(String userId) {
        User reader = person(userId);
        return announcements.findAllByOrderByCreatedAtDesc().stream()
                .filter(a -> reader.getRole() != User.Role.EMPLOYEE || a.getDepartment() == null
                        || a.getDepartment() == reader.getDepartment())
                .limit(SHOWN).toList();
    }

    /** @param department empty for everyone */
    public Announcement post(String title, String text, User.Department department, String userId) {
        User author = person(userId);
        Announcement a = new Announcement();
        a.setTitle(clean(title, TITLE, "title"));
        a.setText(clean(text, TEXT, "message"));
        a.setDepartment(department);
        a.setAuthorId(author.getId());
        a.setAuthorName(author.getName());
        a.setCreatedAt(LocalDateTime.now());
        a = announcements.save(a);
        bell.tell(users.findAll().stream()
                .filter(u -> u.isVerified() && u.isActive() && !u.getId().equals(userId))
                .filter(u -> department == null || u.getDepartment() == department)
                .map(User::getId).toList(), "Announcement: " + a.getTitle(), link(a.getId()));
        log(userId, "ANNOUNCEMENT_POST", a, "posted for " + (department == null ? "everyone" : department));
        return a;
    }

    /** Also takes it away from behind the bell, so nobody follows a link to nothing. */
    public void remove(String id, String userId) {
        announcements.findById(id).ifPresent(a -> {
            announcements.delete(a);
            bell.forget(link(id));
            log(userId, "ANNOUNCEMENT_DELETE", a, "deleted");
        });
    }

    static String link(String id) {
        return "/app/announcements?show=" + id;
    }

    private User person(String id) {
        return users.findById(id).orElseThrow(() -> new IllegalArgumentException("Your account could not be found"));
    }

    private static String clean(String typed, int most, String what) {
        String text = typed == null ? "" : typed.strip();
        if (text.isEmpty() || text.length() > most) {
            throw new IllegalArgumentException("Write a " + what + " of up to " + most + " characters");
        }
        return text;
    }

    private void log(String userId, String action, Announcement a, String what) {
        audit.logAction(userId, action, "ANNOUNCEMENT", a.getId(), "Announcement " + what + ": " + a.getTitle(),
                Map.of("title", a.getTitle()), null, null);
    }
}
