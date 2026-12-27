package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * Completed comparison of all five controls. Never changes.
 *
 * <p>
 * Save it in the same transaction as its five findings: the database checks them together at commit.
 */
@Entity
@Immutable
@Table(name = "assessment")
public class Assessment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "run_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "review_id", nullable = false, updatable = false)
	private Review review;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "response_id", updatable = false)
	private Response response;

	@Column(name = "run_no", nullable = false, updatable = false)
	private int runNo;

	@Column(name = "assessed_at", nullable = false, updatable = false)
	private Instant assessedAt;

	@Column(name = "passed_count", nullable = false, updatable = false)
	private int passedCount;

	/** For Hibernate. */
	protected Assessment() {
	}

	public Assessment(Review review, Response response, int runNo, Instant assessedAt, int passedCount) {
		this.review = review;
		this.response = response;
		this.runNo = runNo;
		this.assessedAt = assessedAt;
		this.passedCount = passedCount;
	}

	public Long getId() {
		return id;
	}

	public Review getReview() {
		return review;
	}

	public Response getResponse() {
		return response;
	}

	public int getRunNo() {
		return runNo;
	}

	public Instant getAssessedAt() {
		return assessedAt;
	}

	public int getPassedCount() {
		return passedCount;
	}

}
