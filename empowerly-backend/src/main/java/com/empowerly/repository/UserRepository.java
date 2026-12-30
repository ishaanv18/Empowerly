package com.empowerly.repository;

import com.empowerly.model.User;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Repository
public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    List<User> findByRole(User.Role role);

    List<User> findByDepartment(User.Department department);

    List<User> findByManagerId(String managerId);

    List<User> findByVerified(boolean verified);

    /** Everyone asked for, in one trip to the database. People who no longer exist are left out. */
    default Map<String, User> byId(Collection<String> ids) {
        return findAllById(ids.stream().filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }
}
