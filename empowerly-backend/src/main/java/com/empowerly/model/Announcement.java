package com.empowerly.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/** News from HR or an admin. */
@Document(collection = "announcements")
@Data
public class Announcement {

    @Id
    private String id;

    private String title;
    private String text;
    private User.Department department; // Empty when it is for everyone
    private String authorId;
    private String authorName;
    private LocalDateTime createdAt;
}
