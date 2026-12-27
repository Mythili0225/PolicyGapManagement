# PolicyGapManagement development guide

Work inside this repository. Use Windows PowerShell commands for local setup. Keep the existing Sathiyam application, its data, ports and settings untouched.

## Sources

Start with the document links in README.md. Read the relevant workbook sheets with an XLSX-aware reader and inspect the HTML mockup for UI behavior. If a workbook cannot be read, say which one and ask for the relevant excerpt. Surface conflicts before changing business behavior.

- Requirements define FR-01 through FR-14 and AC-01 through AC-18.
- Basic design defines nine screens and API operations A01 through A16.
- Detailed design defines field checks, state transitions, transaction boundaries and the PostgreSQL schema.
- Keep the approved layout, English and Japanese, and background #F2F6F6. The HTML file is a simulated UI reference. Keep demo shortcuts out of deployed authentication.

## Implementation

Use Java 21, Spring Boot, Maven Wrapper, Spring Data JPA, Flyway, PostgreSQL and Vue 3. Use the base package com.policygapmanagement. Plan local ports 8081 for the API, 5173 for Vue and 5433 for PostgreSQL on the host. Check availability before starting services. Use policygapmanagement_db and isolated Docker volumes. Use Azurite for simulated report storage. Keep credentials in ignored local configuration and provide placeholder examples.

Only the security officer signs in. Preload assignments. Simulate IT responses and label them clearly. Do not introduce a project manager login or live endpoint monitoring.

Enforce access, state transitions and approval checks on the server. Missing values remain unverified. A positive idle time at the permitted maximum passes. Preserve original findings, prior response versions and return reasons. Reassess every control after acceptance. Approval requires five passes, any required evidence accepted and explicit officer confirmation. Commit the review changes and audit events in the same database transaction.

## Workflow

Implement one requested increment at a time. List changed files, verification commands, results and pending checks. Use synthetic test data only. Keep the Maven Wrapper and frontend lockfile tracked. Never print secrets or include them in commits. Leave Git pushes and Azure deployments to explicit user instructions.
