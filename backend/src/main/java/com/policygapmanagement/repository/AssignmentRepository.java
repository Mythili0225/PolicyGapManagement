package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Assignment;

/** Assignments are preloaded, so they can only be read. */
public interface AssignmentRepository extends Repository<Assignment, Long> {

	Optional<Assignment> findById(Long id);

}
