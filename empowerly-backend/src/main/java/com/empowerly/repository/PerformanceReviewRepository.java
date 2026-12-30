package com.empowerly.repository;

import com.empowerly.model.PerformanceReview;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PerformanceReviewRepository extends MongoRepository<PerformanceReview, String> {

    Optional<PerformanceReview> findByEmployeeIdAndCycleId(String employeeId, String cycleId);

    List<PerformanceReview> findByCycleId(String cycleId);

    /** Only what is needed to count them. */
    @org.springframework.data.mongodb.repository.Query(value = "{ 'cycleId': { $in: ?0 } }", fields = "{ 'cycleId': 1, 'status': 1 }")
    List<PerformanceReview> findStatusesByCycleIdIn(List<String> cycleIds);

    List<PerformanceReview> findByEmployeeId(String employeeId);

    List<PerformanceReview> findByCycleIdAndStatus(String cycleId, PerformanceReview.ReviewStatus status);

    Long countByCycleId(String cycleId);

    Long countByCycleIdAndStatus(String cycleId, PerformanceReview.ReviewStatus status);
}
