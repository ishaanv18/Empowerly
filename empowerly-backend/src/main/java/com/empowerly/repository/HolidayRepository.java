package com.empowerly.repository;

import com.empowerly.model.Holiday;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface HolidayRepository extends MongoRepository<Holiday, String> {
    List<Holiday> findAllByOrderByDateAsc();
}
