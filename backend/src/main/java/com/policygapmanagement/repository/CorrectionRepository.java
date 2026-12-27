package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Correction;

/** Correction requests. */
public interface CorrectionRepository extends Repository<Correction, Long> {

	Correction save(Correction correction);

	/** Empty if the correction belongs to another officer's review. */
	Optional<Correction> findByIdAndAssessmentReviewOfficerId(Long id, Long officerId);

	/** The request for the latest run. Empty if that run passed or has no request yet. */
	@Query("""
			select c from Correction c
			where c.assessment.review.id = :reviewId
			  and c.assessment.runNo = (select max(a.runNo) from Assessment a where a.review.id = :reviewId)""")
	Optional<Correction> findCurrent(Long reviewId);

}
