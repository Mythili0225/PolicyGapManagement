package com.policygapmanagement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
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

}
