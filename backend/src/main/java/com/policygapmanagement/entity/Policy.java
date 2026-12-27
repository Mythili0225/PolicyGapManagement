package com.policygapmanagement.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** One version of a client agreement. Preloaded and read-only. */
@Entity
@Immutable
@Table(name = "policy")
public class Policy {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "policy_id")
	private Long id;

	@Column(name = "client_ref", nullable = false, updatable = false, length = 40)
	private String clientRef;

	@Column(name = "project_ref", nullable = false, updatable = false, length = 40)
	private String projectRef;

	@Column(name = "version", nullable = false, updatable = false, length = 40)
	private String version;

	@Column(name = "effective_date", nullable = false, updatable = false)
	private LocalDate effectiveDate;

	/** For Hibernate. */
	protected Policy() {
	}

	public Long getId() {
		return id;
	}

	public String getClientRef() {
		return clientRef;
	}

	public String getProjectRef() {
		return projectRef;
	}

	public String getVersion() {
		return version;
	}

	public LocalDate getEffectiveDate() {
		return effectiveDate;
	}

}
