package com.policygapmanagement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.CorrectionItem;

/** Gaps in a correction request. They can be added and read, but not changed. */
public interface CorrectionItemRepository extends Repository<CorrectionItem, Long> {

	<S extends CorrectionItem> List<S> saveAll(Iterable<S> items);

	@EntityGraph(attributePaths = "finding.setting.rule")
	List<CorrectionItem> findByCorrectionId(Long correctionId);

	/** The items of every request of a review. */
	@EntityGraph(attributePaths = "finding.setting.rule")
	List<CorrectionItem> findByCorrectionAssessmentReviewId(Long reviewId);

}
