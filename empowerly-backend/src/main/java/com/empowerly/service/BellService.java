package com.empowerly.service;

import com.empowerly.model.Notification;
import com.empowerly.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** The notifications inside the app. */
@Service
@RequiredArgsConstructor
public class BellService {

    static final int DAYS_KEPT = 90;
    private static final Logger logger = LoggerFactory.getLogger(BellService.class);

    private final NotificationRepository notifications;

    public record View(long unread, List<Notification> items) {
    }

    public View view(String userId) {
        return new View(notifications.countByUserIdAndReadFalse(userId),
                notifications.findTop30ByUserIdOrderByCreatedAtDesc(userId));
    }

    /** Only up to the newest one the person has seen, so one that arrives meanwhile stays unread. */
    public void read(String userId, LocalDateTime upTo) {
        List<Notification> seen = notifications.findByUserIdAndReadFalse(userId).stream()
                .filter(n -> !n.getCreatedAt().isAfter(upTo)).toList();
        seen.forEach(n -> n.setRead(true));
        notifications.saveAll(seen);
    }

    /** Never throws: a missed notification must not undo the request or approval behind it. */
    public void tell(Collection<String> userIds, String text, String link) {
        try {
            LocalDateTime now = LocalDateTime.now();
            notifications.saveAll(userIds.stream().distinct().map(id -> {
                Notification n = new Notification();
                n.setUserId(id);
                n.setText(text);
                n.setLink(link);
                n.setCreatedAt(now);
                return n;
            }).toList());
        } catch (Exception e) {
            logger.error("Could not save the notification for {}", link, e);
        }
    }

    /** For something that was taken back. */
    public void forget(String link) {
        notifications.deleteByLink(link);
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void clearOld() {
        notifications.deleteByCreatedAtBefore(LocalDateTime.now().minusDays(DAYS_KEPT));
    }
}
