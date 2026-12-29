package com.empowerly.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.index.Indexed;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "users")
public class User {

    @Id
    private String id;

    private String name;

    @Indexed(unique = true)
    private String email;

    // Never send the hash to a browser, wherever a User appears in a response
    @JsonIgnore
    private String password;

    private LocalDate dateOfBirth;

    private Department department;

    private Role role;

    // Who can answer this person's leave and corrections, besides HR and admins. Null when nobody is set
    private String managerId;

    private boolean verified = false;

    private boolean active = true;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    // Two-step sign-in. The secrets are encrypted and the recovery codes hashed; none of them leave the server.
    private boolean mfaEnabled = false;

    @JsonIgnore
    private String mfaSecret;

    @JsonIgnore
    private String mfaPendingSecret;

    @JsonIgnore
    private long mfaLastStep = -1;

    @JsonIgnore
    private List<String> mfaRecoveryCodes = new ArrayList<>();

    // Sign-ins older than this no longer count. Set when the password is reset.
    @JsonIgnore
    private Instant signedOutBefore;

    public enum Department {
        FINANCE,
        HR,
        BACKEND,
        FRONTEND,
        DEVOPS
    }

    public enum Role {
        ADMIN,
        HR,
        EMPLOYEE
    }
}
