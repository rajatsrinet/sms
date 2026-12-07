package com.sms.student.profile;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** All queries are limited to the caller's subscription by Hibernate's tenant filter. */
public interface StudentProfileRepository
        extends JpaRepository<StudentProfile, UUID>, JpaSpecificationExecutor<StudentProfile> {

    Optional<StudentProfile> findByUserId(UUID userId);

    Optional<StudentProfile> findFirstByEmailAndUserIdIsNull(String email);
}
