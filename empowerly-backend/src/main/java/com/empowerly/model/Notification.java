package com.empowerly.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/** One line behind the bell. The link is a page of the app, such as /app/leave. */
@Document(collection = "notifications")
@Data
public class Notification {

    @Id
    private String id;

    private String userId;
    private String text;
    private String link;
    private boolean read;
    private LocalDateTime createdAt;
}
