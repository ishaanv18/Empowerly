package com.empowerly.service;

import com.empowerly.model.Announcement;
import com.empowerly.model.User;
import com.empowerly.repository.AnnouncementRepository;
import com.empowerly.repository.NotificationRepository;
import com.empowerly.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AnnouncementTest {

    private final AnnouncementRepository store = mock(AnnouncementRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final BellService bell = mock(BellService.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final AnnouncementService news = new AnnouncementService(store, users, bell, audit);

    private User person(String id, User.Role role, User.Department department) {
        User u = new User();
        u.setId(id);
        u.setName(id);
        u.setRole(role);
        u.setDepartment(department);
        u.setVerified(true);
        when(users.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    @BeforeEach
    void company() {
        User unverified = person("new", User.Role.EMPLOYEE, User.Department.BACKEND);
        unverified.setVerified(false);
        User inactive = person("left", User.Role.EMPLOYEE, User.Department.BACKEND);
        inactive.setActive(false);
        List<User> all = List.of(person("hr", User.Role.HR, User.Department.HR),
                person("boss", User.Role.ADMIN, User.Department.FINANCE),
                person("asha", User.Role.EMPLOYEE, User.Department.BACKEND),
                person("mei", User.Role.EMPLOYEE, User.Department.FRONTEND),
                person("nodept", User.Role.EMPLOYEE, null), unverified, inactive);
        when(users.findAll()).thenReturn(all);
        when(store.save(any())).thenAnswer(i -> {
            Announcement a = i.getArgument(0);
            a.setId("n1");
            return a;
        });
    }

    @Test
    void everyoneButTheAuthorIsTold() {
        Announcement a = news.post("  Office closed ", " On Friday.\nSee you Monday. ", null, "hr");
        assertEquals("Office closed", a.getTitle());
        assertEquals("On Friday.\nSee you Monday.", a.getText());
        assertEquals("hr", a.getAuthorName());
        assertNotNull(a.getCreatedAt());
        verify(bell).tell(List.of("boss", "asha", "mei", "nodept"), "Announcement: Office closed",
                "/app/announcements?show=n1");
        verify(audit).logAction(eq("hr"), eq("ANNOUNCEMENT_POST"), any(), eq("n1"), any(), any(), any(), any());
    }

    @Test
    void oneDepartmentIsToldAndNobodyElseReadsIt() {
        Announcement backend = news.post("Release", "Tonight", User.Department.BACKEND, "hr");
        verify(bell).tell(eq(List.of("asha")), any(), any());
        Announcement everyone = new Announcement();
        when(store.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(backend, everyone));
        assertEquals(List.of(backend, everyone), news.view("asha"));
        assertEquals(List.of(everyone), news.view("mei"));
        assertEquals(List.of(everyone), news.view("nodept"));
        assertEquals(List.of(backend, everyone), news.view("hr"));
        assertEquals(List.of(backend, everyone), news.view("boss"));
    }

    @Test
    void emptyOrTooLongTextIsRefusedBeforeAnyoneIsTold() {
        for (String[] bad : new String[][] { { " ", "x" }, { null, "x" }, { "x", "" }, { "t".repeat(101), "x" },
                { "x", "t".repeat(3001) } }) {
            assertThrows(IllegalArgumentException.class, () -> news.post(bad[0], bad[1], null, "hr"));
        }
        verifyNoInteractions(bell, audit);
        verify(store, never()).save(any());
        assertDoesNotThrow(() -> news.post("t".repeat(100), "t".repeat(3000), null, "hr"));
    }

    @Test
    void deletingAlsoClearsTheBell() {
        Announcement a = new Announcement();
        a.setId("n1");
        a.setTitle("Oops");
        when(store.findById("n1")).thenReturn(Optional.of(a));
        NotificationRepository lines = mock(NotificationRepository.class);
        new AnnouncementService(store, users, new BellService(lines), audit).remove("n1", "boss");
        verify(store).delete(a);
        verify(lines).deleteByLink("/app/announcements?show=n1");
        verify(audit).logAction(eq("boss"), eq("ANNOUNCEMENT_DELETE"), any(), any(), any(), any(), any(), any());
        news.remove("missing", "boss");
        verifyNoInteractions(bell);
    }
}
