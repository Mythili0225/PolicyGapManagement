package com.policygapmanagement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Response;

/** IT responses. Every version is kept. */
public interface ResponseRepository extends Repository<Response, Long> {

	Response save(Response response);

	/** Empty if the response belongs to another officer's review. */
	Optional<Response> findByIdAndCorrectionAssessmentReviewOfficerId(Long id, Long officerId);

	/** The review to lock before the response is loaded. Empty if it belongs to another officer. */
	@Query("""
			select r.id from Response p join p.correction.assessment.review r
			where p.id = :id and r.officer.id = :officerId""")
	Optional<Long> findReviewId(Long id, Long officerId);

	/** All versions, latest first. */
	List<Response> findByCorrectionIdOrderByVersionDesc(Long correctionId);

	/** Every version of every request of a review, first one first. */
	List<Response> findByCorrectionAssessmentReviewIdOrderByCorrectionAssessmentRunNoAscVersionAsc(Long reviewId);

}
