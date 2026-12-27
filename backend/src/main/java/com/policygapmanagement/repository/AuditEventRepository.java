package com.policygapmanagement.repository;

import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.AuditEvent;

/** Append-only history. */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

	AuditEvent save(AuditEvent event);

	/**
	 * Up to 50 events, newest first. Start with {@code ScrollPosition.keyset()}, then pass the position of the
	 * last event received. Events added in between do not shift the pages.
	 */
	@EntityGraph(attributePaths = "officer")
	Window<AuditEvent> findFirst50ByReviewIdOrderByOccurredAtDescIdDesc(Long reviewId, ScrollPosition position);

}
