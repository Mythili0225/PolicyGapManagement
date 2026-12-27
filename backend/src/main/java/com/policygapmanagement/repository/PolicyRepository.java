package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Policy;

/** Policies are preloaded, so they can only be read. */
public interface PolicyRepository extends Repository<Policy, Long> {

	Optional<Policy> findById(Long id);

	Optional<Policy> findByClientRefAndProjectRefAndVersion(String clientRef, String projectRef, String version);

}
