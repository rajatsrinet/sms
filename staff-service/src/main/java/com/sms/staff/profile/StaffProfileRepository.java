package com.sms.staff.profile;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** All queries are limited to the caller's subscription by Hibernate's tenant filter. */
public interface StaffProfileRepository
        extends JpaRepository<StaffProfile, UUID>, JpaSpecificationExecutor<StaffProfile> {

    Optional<StaffProfile> findByUserId(UUID userId);

    Optional<StaffProfile> findFirstByEmailAndUserIdIsNull(String email);
}
