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

	/**
	 * Reviews of one officer with the result of their latest run. A null client or status matches all.
	 *
	 * <p>
	 * One statement, so every value comes from the same moment. A run number is unique within a review, and the
	 * gaps are counted in a subquery, so each review appears once.
	 */
	@Query("""
			select new com.policygapmanagement.repository.AssignedReview(r.id, r.status, r.revision, a, run.passedCount,
			    (select count(f) from Finding f
			     where f.assessment = run and f.outcome = com.policygapmanagement.common.FindingOutcome.GAP))
			from Review r
			join r.assignment a
			left join Assessment run on run.review = r
			    and run.runNo = (select max(latest.runNo) from Assessment latest where latest.review = r)
			where r.officer.id = :officerId
			  and (:clientRef is null or a.clientRef = :clientRef)
			  and (:status is null or r.status = :status)
			order by a.clientRef, r.id""")
	List<AssignedReview> findAssigned(Long officerId, String clientRef, ReviewStatus status);

	/** Empty if the review belongs to another officer. */
	@EntityGraph(attributePaths = { "assignment", "policy" })
	Optional<Review> findByIdAndOfficerId(Long id, Long officerId);

	/**
	 * Loads a review for a command that changes it. Another command for the same review waits until this
	 * transaction ends, and then sees what it saved. The assignment and policy are read when first used, because
	 * the runtime account may not lock them.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from Review r where r.id = :id and r.officer.id = :officerId")
	Optional<Review> findForUpdate(Long id, Long officerId);

	/** Whether a review has confirmed the policy, which freezes it for all of them. */
	@Query("select count(r) > 0 from Review r where r.policy.id = :policyId and r.confirmedAt is not null")
	boolean findFrozen(Long policyId);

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
