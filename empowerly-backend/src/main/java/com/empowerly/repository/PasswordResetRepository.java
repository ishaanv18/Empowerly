package com.empowerly.repository;

import com.empowerly.model.PasswordReset;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface PasswordResetRepository extends MongoRepository<PasswordReset, String> {
}
