# PolicyGapManagement frontend

Vue 3, TypeScript and Vite. Officers can sign in and out (S01), see their reviews on the dashboard (S02), check the client, project, employee and agreement of a review (S03), confirm its security requirements (S04), assess the device (S05), request corrections (S06), review the evidence (S07), and approve the device and print its report (S08). The audit history (S09) is not built yet.

Run every command in Windows PowerShell from the `frontend` folder. You need Node.js 26 (or 24.15 and later).

## Set up

```powershell
npm ci
```

This installs the exact versions in `package-lock.json`. Use `npm install <package>` only to add or update a dependency, and commit the changed lockfile.

## Develop

Start the backend first (see [backend/README.md](../backend/README.md)), then:

```powershell
npm run dev
```

Open http://localhost:5173 and sign in with your `officer_demo` password (see [Sample data](../backend/README.md#sample-data)). Press Ctrl+C to stop. The command fails if port 5173 is in use.

To check the connection through the development server:

```powershell
# Expected: "status":"UP"
curl.exe -s http://localhost:5173/actuator/health
```

## Check and build

```powershell
npm run type-check
npm run lint
npm run format:check
npm test
npm run build
```

`npm test` runs every test once and needs no backend. To run one file, use `npx vitest run src/views/__tests__/authentication.spec.ts`. `dashboard.spec.ts`, `assignment.spec.ts`, `requirements.spec.ts`, `device.spec.ts`, `gaps.spec.ts`, `evidence.spec.ts` and `approval.spec.ts` cover S02 to S08 in the same way. They all use `fakeBackend.ts`, which follows the session, CSRF and filter rules of the real backend.

`npm run build` also runs the type check and writes to `dist`. `npm run lint:fix` and `npm run format` correct files in place. `npm run test:watch` reruns tests as you edit.

## Backend connection

Code uses relative URLs such as `/api/v1/session`. The development server forwards `/api/` and `/actuator/health` to `http://127.0.0.1:8081`, so the browser sees one origin and the backend needs no CORS rules. In deployment, Spring Boot serves the built files from the same origin.

http://localhost:5173/setup shows whether the backend can be reached. It exists only in development, not in the production build.

## Sign-in

| Path                      | Screen                    | Access             |
| ------------------------- | ------------------------- | ------------------ |
| `/login`                  | S01 Sign in               | Public             |
| `/home`                   | S02 Dashboard             | Signed-in officers |
| `/projects/:reviewId`     | S03 Clients and projects  | Signed-in officers |
| `/requirements/:reviewId` | S04 Security requirements | Signed-in officers |
| `/devices/:reviewId`      | S05 Device assessment     | Signed-in officers |
| `/gaps/:reviewId`         | S06 Gaps and corrections  | Signed-in officers |
| Anything else             | Leads to `/home`          |                    |

| File                   | Task                                                       |
| ---------------------- | ---------------------------------------------------------- |
| `views/SignInView.vue` | Form, required fields, focus                               |
| `stores/session.ts`    | Officer, CSRF token, sign-in, sign-out                     |
| `services/session.ts`  | Calls to `/api/v1/session` (A01 to A03)                    |
| `router/index.ts`      | Route guard, and the way back to S01 after any 401         |
| `utils/apiFailure.ts`  | Reduces an error to a message key and, for 5xx, a trace ID |

**Workflow**

1. Before the first screen, and before every protected one, the route guard calls A01. The answer says who is signed in and supplies the CSRF token.
2. Signing in sends `loginName` and `password` with the token in `X-CSRF-TOKEN`. Only the login ID is trimmed. The form clears the password at once.
3. The store keeps the officer and the new token from the response, and `/home` opens.
4. Signing out calls A03, clears the store, opens `/login` and gets a new token. If the backend cannot confirm it, the officer stays signed in and sees why, because the session may still be open.

**Errors**

| Answer                     | What happens                                                            |
| -------------------------- | ----------------------------------------------------------------------- |
| 401 at sign-in             | Message M01. The login ID stays, the password is cleared                |
| 401 later, session expired | Back to `/login` with M01                                               |
| 403                        | The token is renewed and the request sent once more. Then M02           |
| 500                        | M11 with the trace ID, which is also in the backend log                 |
| Timeout or no connection   | A message. Submitting again also gets a missing token, without a reload |

**Rules to keep**

- The password, the officer and the CSRF token are held in memory only. Never put them in browser storage, URLs or logs.
- The session cookie is `HttpOnly`, so no code here reads it.
- A new route is protected automatically. The guard only improves navigation: the backend checks every request itself.

## Dashboard

Shows the reviews and counts from `GET /api/v1/reviews` (A04, see [backend/README.md](../backend/README.md#review-list-a04)). The browser only displays them. It never calculates a count.

| File                            | Task                                                           |
| ------------------------------- | -------------------------------------------------------------- |
| `views/DashboardView.vue`       | Puts the screen together, with loading, empty and error states |
| `components/NavigationMenu.vue` | Left menu                                                      |
| `components/ReviewFilters.vue`  | Client and status filter, Clear, Refresh                       |
| `components/SummaryCards.vue`   | The four counts                                                |
| `components/SelectedReview.vue` | Selected review and its next action                            |
| `components/WorkflowSteps.vue`  | Progress from requirements to report                           |
| `components/ReviewTable.vue`    | Reviews by client                                              |
| `components/StatusBadge.vue`    | Status as colored text                                         |
| `stores/reviews.ts`             | List, filters and selected review                              |
| `utils/workflow.ts`             | Step, next screen and color of each status                     |

- The list is read when the screen opens, when a filter changes and on Refresh. If answers overlap, only the last request counts.
- Open leads to S03. The review opened last stays selected.
- Until the officer opens a review, the first one that is not approved is selected.
- If reading fails, the old data is removed, because it may no longer match the filters.
- Filters and selection last until sign-out or a page reload. Signing out or an expired session clears every review from memory.

**Adding a screen**

Menu entries and the next action are unavailable until a route with their name exists. The names are in `SCREENS` in `utils/workflow.ts`. For S09, add a route named `history` with a `:reviewId` parameter and `meta: { menu: true }`. The menu entry then works without further changes.

**Known limits**

- The client filter offers the clients seen so far. A new client appears after a refresh without filters.
- An idle dashboard notices an expired session only at the next action.

## Clients and projects

Shows who and what is under review, from `GET /api/v1/reviews/{id}` (A05, see [backend/README.md](../backend/README.md#review-details-a05)). Nothing can be changed here, and opening it confirms nothing.

| File                          | Task                                                       |
| ----------------------------- | ---------------------------------------------------------- |
| `views/AssignmentView.vue`    | The screen, with loading and error states                  |
| `components/DetailList.vue`   | A titled group of values                                   |
| `components/ScreenButton.vue` | Button to another screen, unavailable until that is built  |
| `stores/reviewDetail.ts`      | The open review. Cleared at sign-out and on session expiry |
| `types/reviewDetail.ts`       | Shape of the A05 answer                                    |

**Navigation**

- Officers get here with Open or the next action on the dashboard, or from the menu, which uses the selected review.
- The address contains the review ID, so reloading or a saved link opens the same review. The browser's Back button works too.
- Returning to the dashboard keeps the filters and the selected review.
- An invalid ID, or a review of another officer, shows M03 and the way back to the dashboard.

**Known limits**

- The officer compares the assignment here, but confirms it on S04 with the first acknowledgement.
- The agreement is shown by version, date and number of controls. The document opens on S04.

## Security requirements

The officer compares the five requirements with the agreement, corrects them if needed and confirms them with A06 (see [backend/README.md](../backend/README.md#confirm-requirements-a06)). Confirming cannot be undone.

| File                               | Task                                                             |
| ---------------------------------- | ---------------------------------------------------------------- |
| `views/RequirementsView.vue`       | The screen, its draft, the acknowledgements and the confirmation |
| `components/RequirementsTable.vue` | The five requirements, editable or read-only                     |
| `components/AgreementViewer.vue`   | The agreement PDF in Japanese or English                         |
| `components/ModalDialog.vue`       | Dialog frame. Escape closes it                                   |
| `components/ReviewHeader.vue`      | Progress and summary, shared with S03                            |
| `utils/controls.ts`                | Allowed values of each control                                   |

- Requirements can be edited until any review confirms the agreement version. After that they are read-only. Another review of the same version can still confirm them unchanged.
- The clause and the operator are shown but cannot be changed.
- Both acknowledgements are needed. The backend checks them too.
- Switching the language keeps the draft.
- M09 means the review has changed since it was read. M12 means the browser cannot tell whether the confirmation was saved. In both cases, load the latest version before trying again.
- The PDF is fetched with the session and held in memory. "Open in a new tab" and "Download" are there for browsers that cannot show a PDF inside the page.

**Known limits**

- Leaving the screen or reloading the page discards the draft.

## Device assessment

The officer enters the settings IT reported, with their source and time, and sends them with A07 (see [backend/README.md](../backend/README.md#assess-a-device-a07)). The backend compares them. The browser never decides whether a value passes.

| File                                 | Task                                               |
| ------------------------------------ | -------------------------------------------------- |
| `views/DeviceView.vue`               | The screen, its input, drafts and the confirmation |
| `components/DeviceSettingsTable.vue` | Requirements next to the settings and results      |
| `components/AssessmentSummary.vue`   | Total, passed, gaps and unverified                 |

- "Run assessment" needs every detail and asks for confirmation, because the settings cannot change afterwards. If something is missing, it names it and sends nothing.
- "Save draft" is available while something is missing. The draft is still there when the review is opened again.
- A value is shown as unverified until it, the source and the time are valid.
- Times are entered and shown in Japan Standard Time, whatever the time zone of the computer. A time in the future is refused.
- After an assessment, the screen shows the latest results and is read-only.

**Known limits**

- Leaving the screen or reloading the page discards input that was not saved.

## Gaps and corrections

The officer sends all gaps of the latest assessment to the IT team in one request (A08). For the demo, the officer can then create the IT response as well (A09). See [backend/README.md](../backend/README.md#request-corrections-a08). The backend finds the gaps itself. The browser sends only the due date and instructions.

| File                               | Task                                                        |
| ---------------------------------- | ----------------------------------------------------------- |
| `views/GapView.vue`                | The screen, its gaps, reports and the confirmation          |
| `components/CorrectionForm.vue`    | Due date and instructions                                   |
| `components/CorrectionDetails.vue` | The registered request and every version of the IT response |
| `components/SimulationPanel.vue`   | The demo, set apart with a dashed border and its own label  |
| `components/DataTable.vue`         | Frame of the read-only tables                               |
| `utils/controlValue.ts`            | Values and requirements in the current language             |

- The due date is today or later in Japan. The instructions have 1 to 1000 characters.
- The request needs a confirmation, because it cannot be changed afterwards. No email or notification is sent.
- The demo offers only the scenarios that A05 lists in `request.scenarios`. Without any, it is hidden.
- After a response, the gaps stay open. Only accepted evidence and a new assessment (S07) can close them.
- A new request starts without reports. Those of the request before no longer belong to it.

**Known limits**

- Only the latest request is shown, with all its responses and the reports of the latest one.
- Leaving the screen or reloading the page discards input that was not saved.

## Evidence review

S07 is a dialog on S06, as in the design, so it has no route. "Verify evidence" opens it. After the decision, "View evidence" opens the same dialog for reading only. See [backend/README.md](../backend/README.md#review-the-evidence-a10-to-a13).

| File                            | Task                                                        |
| ------------------------------- | ----------------------------------------------------------- |
| `components/EvidencePanel.vue`  | The dialog: list of reports, marks and both decisions       |
| `components/EvidenceReport.vue` | One report, with its requirement, values and PDF            |
| `components/ReturnForm.vue`     | The reason for a return                                     |
| `components/PdfViewer.vue`      | Loads and shows a PDF. Also used for the agreement on S04   |
| `utils/evidence.ts`             | Joins each report with its requirement and derives its mark |

- The PDF comes through the API as a blob. No storage address reaches the browser.
- `OPEN` is sent when the browser has displayed the PDF. Where it cannot show PDFs, it is sent when the officer opens the new tab or the download. If loading fails, nothing is marked.
- Accepting is unavailable until every report is reviewed, and while a report is missing or names another device. The backend checks all of it again.
- Both decisions ask first. Accepting never approves the device.

**Known limits**

- The reports of earlier versions are kept and A10 returns them, but A05 describes only those of the latest version. The screen therefore lists only these.
- A report is one PDF with both languages, so there is no language switch as for the agreement.

## Approval and reports

S08 shows both assessments, the accepted evidence and the conditions of the approval. After the approval (A14) it is read-only and offers the report (A15). See [backend/README.md](../backend/README.md#approve-and-report-a14-and-a15).

| File                             | Task                                                    |
| -------------------------------- | ------------------------------------------------------- |
| `views/ApprovalView.vue`         | The screen, the confirmation and the record of approval |
| `components/ApprovalSummary.vue` | Results, accepted evidence and conditions               |
| `components/ReportPanel.vue`     | Language, preview, CSV and printing                     |

- The approval is offered only if the backend reports every condition as met. It needs the checkbox and a second click in the dialog. The backend checks everything again.
- Reloading the review clears the checkbox, because its content may have changed.
- The backend records every report it generates, so the screen requests one only when the officer asks for it. Printing uses the preview that is already open.
- The report follows the language of the screen until the officer chooses another one.
- To save a PDF, choose "Save as PDF" in the print dialog of the browser.

**Known limits**

- The browser does not tell the screen whether a page was printed or saved.
- Headers and footers with the date and address come from the browser. They can be turned off in its print dialog.

## Languages

Text lives in `src/locales/ja.ts` and `src/locales/en.ts`. Japanese is the default. TypeScript reports an error if the English file is missing a key. Names come from the backend in both languages. Switching keeps everything typed so far, the filters and the open review.

The chosen language is saved in `localStorage` as `policygapmanagement.language`. Nothing else is stored there.

## Folders in `src`

| Folder       | Contents                                                        |
| ------------ | --------------------------------------------------------------- |
| `assets`     | Images                                                          |
| `components` | Reusable parts of screens                                       |
| `layouts`    | Page frame with the header                                      |
| `locales`    | Japanese and English text                                       |
| `router`     | Routes                                                          |
| `services`   | Axios client and backend calls                                  |
| `stores`     | Pinia state                                                     |
| `styles`     | Colors, typography and shared elements from the approved mockup |
| `types`      | Shared TypeScript types                                         |
| `utils`      | Small helper functions                                          |
| `views`      | Screens                                                         |

Tests sit in `__tests__` folders next to the code they cover.

Never put secrets in `VITE_` variables: Vite copies them into the public build. Git ignores `.env` files.
