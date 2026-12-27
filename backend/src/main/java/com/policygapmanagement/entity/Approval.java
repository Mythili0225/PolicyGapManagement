package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** Final sign-off. Shares its primary key with the review. Never changes. */
@Entity
@Immutable
@Table(name = "approval")
public class Approval {

	@Id
	@Column(name = "review_id")
	private Long id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "review_id", nullable = false, updatable = false)
	private Review review;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "run_id", nullable = false, updatable = false)
	private Assessment assessment;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "officer_id", nullable = false, updatable = false)
	private Officer officer;

	@Column(name = "approved_at", nullable = false, updatable = false)
	private Instant approvedAt;

	/** For Hibernate. */
	protected Approval() {
	}

	public Approval(Review review, Assessment assessment, Officer officer, Instant approvedAt) {
		this.review = review;
		this.assessment = assessment;
		this.officer = officer;
		this.approvedAt = approvedAt;
	}

	public Long getId() {
		return id;
	}

	public Review getReview() {
		return review;
	}

	public Assessment getAssessment() {
		return assessment;
	}

	public Officer getOfficer() {
		return officer;
	}

	public Instant getApprovedAt() {
		return approvedAt;
	}

}
