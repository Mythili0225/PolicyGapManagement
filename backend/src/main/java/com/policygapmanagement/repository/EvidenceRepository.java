package com.policygapmanagement.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Evidence;

/** Test reports. They can be added and read, but not changed. */
public interface EvidenceRepository extends Repository<Evidence, Long> {

	<S extends Evidence> List<S> saveAll(Iterable<S> evidence);

	/** Empty if the report belongs to another officer's review. */
	Optional<Evidence> findByIdAndResponseCorrectionAssessmentReviewOfficerId(Long id, Long officerId);

	List<Evidence> findByBlobKeyIn(Collection<String> blobKeys);

	@EntityGraph(attributePaths = "item.finding.setting.rule")
	List<Evidence> findByResponseId(Long responseId);

}
