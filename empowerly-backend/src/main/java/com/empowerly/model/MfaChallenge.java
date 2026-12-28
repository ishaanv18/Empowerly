package com.empowerly.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/** Proof that someone got the password right and still owes a code. It is not a sign-in and opens nothing. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "mfa_challenges")
public class MfaChallenge {

    @Id
    private String id;

    private String userId;

    private Instant createdAt;
}
