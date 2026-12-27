package com.policygapmanagement.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Approval;

/** Sign-offs. They can be added and read, but not changed. */
public interface ApprovalRepository extends Repository<Approval, Long> {

	/** Save it last. The database checks the run and its evidence immediately. */
	Approval save(Approval approval);

	@EntityGraph(attributePaths = { "assessment", "officer" })
	Optional<Approval> findByReviewId(Long reviewId);

}
