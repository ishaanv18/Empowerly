package com.empowerly.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Someone asking HR to put right one past day: a forgotten check-in, or wrong times. */
@Document(collection = "attendance_corrections")
@Data
public class AttendanceCorrection {

    @Id
    private String id;

    private String userId;
    private String userName;

    private LocalDate date;
    private LocalDateTime checkInTime;
    private LocalDateTime checkOutTime;
    private String reason;

    private Leave.LeaveStatus status = Leave.LeaveStatus.PENDING;
    private String remark;
    private String answeredBy;

    private LocalDateTime createdAt;
    private LocalDateTime answeredAt;
}
