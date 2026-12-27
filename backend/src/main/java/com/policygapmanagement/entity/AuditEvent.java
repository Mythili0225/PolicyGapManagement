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

import org.hibernate.annotations.Immutable;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;

/** One entry of the append-only history of a review. */
@Entity
@Immutable
@Table(name = "audit_event")
public class AuditEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "event_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "review_id", nullable = false, updatable = false)
	private Review review;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "officer_id", updatable = false)
	private Officer officer;

	@Enumerated(EnumType.STRING)
	@Column(name = "actor_type", nullable = false, updatable = false, length = 24)
	private ActorType actorType;

	@Enumerated(EnumType.STRING)
	@Column(name = "action", nullable = false, updatable = false, length = 48)
	private AuditAction action;

	@Column(name = "occurred_at", nullable = false, updatable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "outcome", nullable = false, updatable = false, length = 24)
	private AuditOutcome outcome;

	@Column(name = "detail", updatable = false, length = 1500)
	private String detail;

	/** For Hibernate. */
	protected AuditEvent() {
	}

	/** Rejects any other combination than {@code DRAFT_SAVED} with {@code INCOMPLETE}, or the rest with {@code SUCCESS}. */
	public AuditEvent(Review review, Officer officer, ActorType actorType, AuditAction action, Instant occurredAt,
			AuditOutcome outcome, String detail) {
		if ((action == AuditAction.DRAFT_SAVED) != (outcome == AuditOutcome.INCOMPLETE)) {
			throw new IllegalArgumentException(action + " cannot have the outcome " + outcome);
		}
		this.review = review;
		this.officer = officer;
		this.actorType = actorType;
		this.action = action;
		this.occurredAt = occurredAt;
		this.outcome = outcome;
		this.detail = detail;
	}

	public Long getId() {
		return id;
	}

	public Review getReview() {
		return review;
	}

	public Officer getOfficer() {
		return officer;
	}

	public ActorType getActorType() {
		return actorType;
	}

	public AuditAction getAction() {
		return action;
	}

	public Instant getOccurredAt() {
		return occurredAt;
	}

	public AuditOutcome getOutcome() {
		return outcome;
	}

	public String getDetail() {
		return detail;
	}

}
