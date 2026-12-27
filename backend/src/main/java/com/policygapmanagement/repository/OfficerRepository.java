package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Officer;

/** Officers are preloaded, so they can only be read. */
public interface OfficerRepository extends Repository<Officer, Long> {

	Optional<Officer> findById(Long id);

	Optional<Officer> findByLoginNameAndActiveTrue(String loginName);

}
