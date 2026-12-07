package com.sms.staff.school;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Limited to the caller's subscription by Hibernate's tenant filter. */
public interface SchoolRepository extends JpaRepository<School, UUID> {

    List<School> findByActiveTrueOrderByName();
}
