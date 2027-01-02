package com.policygapmanagement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.entity.Correction;

/** Correction requests. */
public interface CorrectionRepository extends Repository<Correction, Long> {

	Correction save(Correction correction);

	/** Empty if the correction belongs to another officer's review. */
	Optional<Correction> findByIdAndAssessmentReviewOfficerId(Long id, Long officerId);

	/** The most recent request of a review, whether or not a later run has passed. */
	Optional<Correction> findFirstByAssessmentReviewIdOrderByAssessmentRunNoDesc(Long reviewId);

	/** Every request of a review, first one first. */
	List<Correction> findByAssessmentReviewIdOrderByAssessmentRunNo(Long reviewId);

	List<Correction> findByAssessmentReviewIdAndStatus(Long reviewId, CorrectionStatus status);

	/** The request for the latest run. Empty if that run passed or has no request yet. */
	@Query("""
			select c from Correction c
			where c.assessment.review.id = :reviewId
			  and c.assessment.runNo = (select max(a.runNo) from Assessment a where a.review.id = :reviewId)""")
	Optional<Correction> findCurrent(Long reviewId);

}
