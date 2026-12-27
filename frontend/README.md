# PolicyGapManagement frontend

Vue 3, TypeScript and Vite. This is the project foundation: it shows a temporary setup screen, with no sign-in or business screens yet.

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

Open http://localhost:5173. Press Ctrl+C to stop. The command fails if port 5173 is in use.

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

`npm run build` also runs the type check and writes to `dist`. `npm run lint:fix` and `npm run format` correct files in place. `npm run test:watch` reruns tests as you edit.

## Backend connection

Code uses relative URLs such as `/api/v1/session`. The development server forwards `/api/` and `/actuator/health` to `http://127.0.0.1:8081`, so the browser sees one origin and the backend needs no CORS rules. In deployment, Spring Boot serves the built files from the same origin.

## Languages

Text lives in `src/locales/ja.ts` and `src/locales/en.ts`. Japanese is the default. TypeScript reports an error if the English file is missing a key. Reloading the page returns to Japanese.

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
