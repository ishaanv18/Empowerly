package com.empowerly.repository;

import com.empowerly.model.MfaChallenge;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface MfaChallengeRepository extends MongoRepository<MfaChallenge, String> {
}
