package com.empowerly.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.DBRef;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "leaves")
public class Leave {

    @Id
    private String id;

    @DBRef
    private User employee;

    private LeaveType leaveType = LeaveType.CASUAL_LEAVE;

    private LocalDate startDate;

    private LocalDate endDate;

    private int numberOfDays; // Working days only

    private String reason;

    private LeaveStatus status = LeaveStatus.PENDING;

    private Boolean isUnpaid = false;

    /** Working days in each year, set on approval. Leave approved before 2027 has none and was counted in the year of approval. */
    private Map<String, Integer> daysByYear;

    private String hrRemarks;

    @DBRef
    private User approvedBy;

    private LocalDateTime approvedAt;

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;

    public enum LeaveType {
        CASUAL_LEAVE,
        SICK_LEAVE,
        PAID_LEAVE
    }

    public enum LeaveStatus {
        PENDING,
        APPROVED,
        REJECTED
    }
}
