package com.policygapmanagement.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.entity.Review;

/** Reviews are preloaded. Change a loaded review inside a transaction to update it. */
public interface ReviewRepository extends Repository<Review, Long> {

	/** Reviews of one officer. A null client or status matches all. */
	@EntityGraph(attributePaths = { "assignment", "policy" })
	@Query("""
			select r from Review r
			where r.officer.id = :officerId
			  and (:clientRef is null or r.assignment.clientRef = :clientRef)
			  and (:status is null or r.status = :status)
			order by r.id""")
	List<Review> findAssigned(Long officerId, String clientRef, ReviewStatus status);

	/** Empty if the review belongs to another officer. */
	@EntityGraph(attributePaths = { "assignment", "policy" })
	Optional<Review> findByIdAndOfficerId(Long id, Long officerId);

	/**
	 * Loads a review for a command that leaves the review itself unchanged, such as marking a report. The
	 * revision still increases by one at commit, so every command invalidates older copies. Do not change the
	 * returned review: that would increase the revision twice. Use {@link #findByIdAndOfficerId} for that.
	 *
	 * <p>
	 * This must be the first time the transaction loads the review. If it is already loaded, the revision does
	 * not increase. Use {@code EntityManager.lock} with {@code OPTIMISTIC_FORCE_INCREMENT} in that case.
	 */
	@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
	@Query("select r from Review r where r.id = :id and r.officer.id = :officerId")
	Optional<Review> findForRevisionIncrement(Long id, Long officerId);

}
