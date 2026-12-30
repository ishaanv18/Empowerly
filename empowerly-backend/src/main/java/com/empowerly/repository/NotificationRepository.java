package com.empowerly.repository;

import com.empowerly.model.Notification;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationRepository extends MongoRepository<Notification, String> {

    List<Notification> findTop30ByUserIdOrderByCreatedAtDesc(String userId);

    List<Notification> findByUserIdAndReadFalse(String userId);

    long countByUserIdAndReadFalse(String userId);

    void deleteByLink(String link);

    void deleteByUserId(String userId);

    void deleteByCreatedAtBefore(LocalDateTime time);
}
