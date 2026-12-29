# PolicyGapManagement frontend

Vue 3, TypeScript and Vite. Officers can sign in and out (S01). The dashboard (S02) is a placeholder, and the other business screens are not built yet.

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

`npm test` runs every test once and needs no backend. To run one file, use `npx vitest run src/views/__tests__/authentication.spec.ts`. It covers sign-in, sign-out and sessions against `fakeBackend.ts`, which follows the session and CSRF rules of the real backend.

`npm run build` also runs the type check and writes to `dist`. `npm run lint:fix` and `npm run format` correct files in place. `npm run test:watch` reruns tests as you edit.

## Backend connection

Code uses relative URLs such as `/api/v1/session`. The development server forwards `/api/` and `/actuator/health` to `http://127.0.0.1:8081`, so the browser sees one origin and the backend needs no CORS rules. In deployment, Spring Boot serves the built files from the same origin.

http://localhost:5173/setup shows whether the backend can be reached. It exists only in development, not in the production build.

## Sign-in

| Path          | Screen                      | Access             |
| ------------- | --------------------------- | ------------------ |
| `/login`      | S01 Sign in                 | Public             |
| `/home`       | S02 Dashboard (placeholder) | Signed-in officers |
| Anything else | Leads to `/home`            |                    |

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

## Languages

Text lives in `src/locales/ja.ts` and `src/locales/en.ts`. Japanese is the default. TypeScript reports an error if the English file is missing a key. Officer names come from the backend in both languages. Switching keeps everything typed so far. Reloading the page returns to Japanese.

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
