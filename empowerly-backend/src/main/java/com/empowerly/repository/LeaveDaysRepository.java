package com.empowerly.repository;

import com.empowerly.model.LeaveDays;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface LeaveDaysRepository extends MongoRepository<LeaveDays, Integer> {

    Optional<LeaveDays> findFirstByYearLessThanEqualOrderByYearDesc(Integer year);
}
