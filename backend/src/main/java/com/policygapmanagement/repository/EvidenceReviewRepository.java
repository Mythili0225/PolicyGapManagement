package com.policygapmanagement.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.EvidenceReview;

/** Review marks. A report without a mark has not been opened. */
public interface EvidenceReviewRepository extends Repository<EvidenceReview, Long> {

	EvidenceReview save(EvidenceReview mark);

	Optional<EvidenceReview> findById(Long evidenceId);

	List<EvidenceReview> findByEvidenceResponseId(Long responseId);

}
