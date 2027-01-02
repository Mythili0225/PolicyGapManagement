package com.policygapmanagement.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.entity.Evidence;

/** Test reports. They can be added and read, but not changed. */
public interface EvidenceRepository extends Repository<Evidence, Long> {

	<S extends Evidence> List<S> saveAll(Iterable<S> evidence);

	/** Empty if the report belongs to another officer's review. */
	Optional<Evidence> findByIdAndResponseCorrectionAssessmentReviewOfficerId(Long id, Long officerId);

	/** The review to lock before the report is loaded. Empty if it belongs to another officer. */
	@Query("""
			select r.id from Evidence e join e.response.correction.assessment.review r
			where e.id = :id and r.officer.id = :officerId""")
	Optional<Long> findReviewId(Long id, Long officerId);

	List<Evidence> findByBlobKeyIn(Collection<String> blobKeys);

	@EntityGraph(attributePaths = "item.finding.setting.rule")
	List<Evidence> findByResponseId(Long responseId);

	/** The reports of every response of a review, first response first. */
	@EntityGraph(attributePaths = { "item.finding.setting.rule", "response.correction" })
	List<Evidence> findByResponseCorrectionAssessmentReviewIdOrderByResponseId(Long reviewId);

	/** The accepted reports of a review, first response first. */
	@EntityGraph(attributePaths = { "item.finding.setting.rule", "response.correction" })
	List<Evidence> findByResponseCorrectionAssessmentReviewIdAndResponseDecisionOrderByResponseId(Long reviewId,
			ResponseDecision decision);

}
