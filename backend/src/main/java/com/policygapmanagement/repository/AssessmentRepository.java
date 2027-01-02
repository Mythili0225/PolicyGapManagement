package com.policygapmanagement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Assessment;

/** Completed runs. They can be added and read, but not changed. */
public interface AssessmentRepository extends Repository<Assessment, Long> {

	/** Save the five findings in the same transaction. */
	Assessment save(Assessment assessment);

	Optional<Assessment> findFirstByReviewIdOrderByRunNoDesc(Long reviewId);

	/** Every run, first one first. */
	List<Assessment> findByReviewIdOrderByRunNo(Long reviewId);

	Optional<Assessment> findByReviewIdAndRunNo(Long reviewId, int runNo);

}
