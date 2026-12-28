package com.empowerly.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** A password reset waiting for its emailed code. One per email: asking again replaces it. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "password_resets")
public class PasswordReset {

    @Id
    private String email;

    private String codeHash;

    private Instant createdAt;
}
