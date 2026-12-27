package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.policygapmanagement.common.ReviewStatus;

/**
 * Review of one assignment against one policy version. Preloaded.
 *
 * <p>
 * {@code revision} detects stale writes. Hibernate increases it when a column of the review changes. Setting the
 * status it already has is not a change.
 */
@Entity
@Table(name = "review")
public class Review {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "review_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "assignment_id", nullable = false, updatable = false)
	private Assignment assignment;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "policy_id", nullable = false, updatable = false)
	private Policy policy;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "officer_id", nullable = false, updatable = false)
	private Officer officer;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 32)
	private ReviewStatus status;

	@Column(name = "confirmed_at")
	private Instant confirmedAt;

	@Version
	@Column(name = "revision", nullable = false)
	private long revision;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	/** For Hibernate. */
	protected Review() {
	}

	/** Confirms the requirements. The database rejects any later change to the timestamp. */
	public void confirm(Instant confirmedAt) {
		this.confirmedAt = confirmedAt;
		this.status = ReviewStatus.READY_TO_ASSESS;
	}

	/** Does not check whether the step is allowed. That is up to the caller. */
	public void changeStatus(ReviewStatus status) {
		this.status = status;
	}

	public Long getId() {
		return id;
	}

	public Assignment getAssignment() {
		return assignment;
	}

	public Policy getPolicy() {
		return policy;
	}

	public Officer getOfficer() {
		return officer;
	}

	public ReviewStatus getStatus() {
		return status;
	}

	public Instant getConfirmedAt() {
		return confirmedAt;
	}

	public long getRevision() {
		return revision;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
