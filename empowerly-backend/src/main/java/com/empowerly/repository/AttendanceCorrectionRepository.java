package com.empowerly.repository;

import com.empowerly.model.AttendanceCorrection;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface AttendanceCorrectionRepository extends MongoRepository<AttendanceCorrection, String> {

    List<AttendanceCorrection> findByUserIdOrderByCreatedAtDesc(String userId);

    List<AttendanceCorrection> findByUserIdInOrderByCreatedAtDesc(List<String> userIds);

    List<AttendanceCorrection> findAllByOrderByCreatedAtDesc();

    void deleteByUserId(String userId);
}
