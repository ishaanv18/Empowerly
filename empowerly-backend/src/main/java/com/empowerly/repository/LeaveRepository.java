package com.empowerly.repository;

import com.empowerly.model.Leave;
import com.empowerly.model.User;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface LeaveRepository extends MongoRepository<Leave, String> {

    List<Leave> findByEmployee(User employee);

    List<Leave> findByEmployeeOrderByCreatedAtDesc(User employee);

    List<Leave> findByEmployeeInOrderByCreatedAtDesc(List<User> employees);

    List<Leave> findByStatus(Leave.LeaveStatus status);

    /** Without the people, who would be loaded again for every row. */
    @Query(fields = "{ 'employee': 0, 'approvedBy': 0 }")
    List<Leave> findDatesByEmployeeAndStatus(User employee, Leave.LeaveStatus status);

    /** Every leave touching the days from first to last: note that last comes before first here. */
    List<Leave> findByStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(List<Leave.LeaveStatus> statuses,
            LocalDate last, LocalDate first);

    List<Leave> findByStatusOrderByCreatedAtAsc(Leave.LeaveStatus status);

    List<Leave> findByEmployeeDepartmentAndStatus(User.Department department, Leave.LeaveStatus status);
}
