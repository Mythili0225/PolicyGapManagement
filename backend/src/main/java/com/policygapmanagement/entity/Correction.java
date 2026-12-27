package com.policygapmanagement.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import com.policygapmanagement.common.CorrectionStatus;

/** Request to IT for all gaps of one run. */
@Entity
@Table(name = "correction")
public class Correction {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "correction_id")
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "run_id", nullable = false, updatable = false)
	private Assessment assessment;

	@Column(name = "owner_team", nullable = false, updatable = false, length = 40)
	private String ownerTeam;

	@Column(name = "due_date", nullable = false, updatable = false)
	private LocalDate dueDate;

	@Column(name = "instructions", nullable = false, updatable = false, length = 1000)
	private String instructions;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private CorrectionStatus status;

	/** For Hibernate. */
	protected Correction() {
	}

	public Correction(Assessment assessment, String ownerTeam, LocalDate dueDate, String instructions) {
		this.assessment = assessment;
		this.ownerTeam = ownerTeam;
		this.dueDate = dueDate;
		this.instructions = instructions;
		this.status = CorrectionStatus.OPEN;
	}

	public void close() {
		this.status = CorrectionStatus.CLOSED;
	}

	public Long getId() {
		return id;
	}

	public Assessment getAssessment() {
		return assessment;
	}

	public String getOwnerTeam() {
		return ownerTeam;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public String getInstructions() {
		return instructions;
	}

	public CorrectionStatus getStatus() {
		return status;
	}

}
