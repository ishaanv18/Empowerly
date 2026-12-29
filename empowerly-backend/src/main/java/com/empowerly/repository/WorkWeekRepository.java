package com.empowerly.repository;

import com.empowerly.model.WorkWeek;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface WorkWeekRepository extends MongoRepository<WorkWeek, String> {
}
