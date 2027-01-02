package com.policygapmanagement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.entity.Finding;

/** Results of a run. They can be added and read, but not changed. */
public interface FindingRepository extends Repository<Finding, Long> {

	<S extends Finding> List<S> saveAll(Iterable<S> findings);

	@EntityGraph(attributePaths = "setting.rule")
	List<Finding> findByAssessmentId(Long assessmentId);

	/** Use {@code GAP} for the failed controls of a run. */
	@EntityGraph(attributePaths = "setting.rule")
	List<Finding> findByAssessmentIdAndOutcome(Long assessmentId, FindingOutcome outcome);

	/**
	 * Failed checks of any run that no accepted and reviewed report for the assigned device has settled. The same
	 * condition as in the approval trigger of migration V6.
	 */
	@Query("""
			select f.id from Finding f
			where f.assessment.review.id = :reviewId
			  and f.outcome <> com.policygapmanagement.common.FindingOutcome.PASS
			  and not exists (
			    select e.id from Evidence e join EvidenceReview m on m.evidence = e
			    where e.item.finding = f
			      and e.item.correction = e.response.correction
			      and e.item.correction.status = com.policygapmanagement.common.CorrectionStatus.CLOSED
			      and e.response.decision = com.policygapmanagement.common.ResponseDecision.ACCEPTED
			      and m.reviewedAt is not null
			      and e.deviceRef = f.assessment.review.assignment.deviceRef)""")
	List<Long> findUnprovenIds(Long reviewId);

}
