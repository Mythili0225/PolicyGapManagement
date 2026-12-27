package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Response;

/** IT responses. Every version is kept. */
public interface ResponseRepository extends Repository<Response, Long> {

	Response save(Response response);

	/** Empty if the response belongs to another officer's review. */
	Optional<Response> findByIdAndCorrectionAssessmentReviewOfficerId(Long id, Long officerId);

	Optional<Response> findFirstByCorrectionIdOrderByVersionDesc(Long correctionId);

}
