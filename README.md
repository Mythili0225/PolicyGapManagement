# PolicyGapManagement

Security Policy Gap Analysis System  
セキュリティポリシー差異分析システム

A security officer checks whether an employee’s laptop meets the new client’s requirements before the employee changes projects.

## Try the prototype

Open the [security officer mockup](docs/03_UI_Mockup/PolicyGapManagement-Security-Officer.html) locally in a browser. Select English or Japanese and sign in to the demo. The application backend and cloud deployment are planned.

1. Open Client B’s banking project for Arjun on PC-001.
2. Confirm the agreement and compare the recorded settings. Two of five checks pass initially.
3. Request corrections for USB storage, personal email uploads and the screen lock.
4. Simulate IT’s response. Inspect each report and mark it reviewed. Return inadequate proof with a reason or accept the set and recheck.
5. After all five checks pass, approve the review and export the report.

All data and IT responses are fictional. The demo does not inspect or change a laptop, monitor uploads or grant project access. Reloading resets the demo.

## Documentation

- [Business analysis](docs/01_Business_Analysis/PolicyGapManagement-Business-Analysis.xlsx)
- [Requirements and acceptance criteria](docs/02_Requirements/PolicyGapManagement-Requirements-Definition.xlsx)
- [Basic design](docs/04_Basic_Design/PolicyGapManagement-Basic-Design.xlsx)
- [Detailed design](docs/05_Detailed_Design/PolicyGapManagement-Detailed-Design.xlsx)

## Planned implementation

| Directory | Purpose |
| --- | --- |
| backend | Java 21, Spring Boot, Spring Security, Maven Wrapper, JPA and Flyway |
| frontend | Vue 3, npm and English/Japanese localization |
| docker | Local PostgreSQL and Azurite services |
| docs | Project documents, mockup and future test and deployment records |

Create empty working directories as needed after cloning. The planned Azure deployment uses App Service, Azure Database for PostgreSQL Flexible Server and private Blob Storage.
