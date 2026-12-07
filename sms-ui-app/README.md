# sms-ui-app

React UI of the School Management System. Vite, React 18, TypeScript, Bootstrap 5, `react-router-dom` 7.
Users sign in with Microsoft Entra External ID (`@azure/msal-react`, authorization code flow with PKCE).
It replaces the earlier Angular app that lived in this repo.

The menu and the pages a user sees depend on the role in their token (`roles` claim). Hiding menus is
only for usability; `student-service` and `staff-service` make the real decision on every call.

| Role | Sees |
|------|------|
| `STUDENT` | Home, My Profile, Contact Us |
| `TEACHER` | + Show Students |
| `PRINCIPAL`, `ADMIN` | + Student Registration, Staff Registration, Show Staff |
| `SUBSCRIPTION_ADMIN` | Staff Registration (admins), Show Students, Show Staff, a school switcher; no Student Registration |
| `SUPER_ADMIN` | Home, My Profile (platform work is done with the sms-ops scripts) |

A signed-in account without an SMS role sees a "No access yet" page.

## Run locally

```bash
npm install
npm run dev        # http://localhost:5173
```

1. Edit `public/config.json` with the `sms-app` registration of the **dev** External ID tenant
   (`clientId`, `authority`). While it still contains the `REPLACE_...` placeholders the app only shows
   a "Sign-in is not configured" notice.
2. Add `http://localhost:5173` as a redirect URI (SPA) of that registration.
3. Start `student-service` (8082) and `staff-service` (8083). The Vite dev server forwards
   `/sms/student` to 8082 and `/sms/staff`, `/sms/schools` to 8083, so the browser uses one origin and
   `apiBaseUrl` stays empty. There is no API Management locally.

## Scripts

| Command | Does |
|---------|------|
| `npm run dev` | dev server with the API proxy |
| `npm test` | unit tests (Vitest + React Testing Library) |
| `npm run typecheck` | `tsc -b` |
| `npm run build` | type-check and build into `dist/` |

## Configuration (`public/config.json`)

Read at start-up, so one build is promoted from dev to prod and only this file differs. It holds public
values only; a browser app cannot keep secrets.

| Key | Meaning |
|-----|---------|
| `clientId`, `authority` | the `sms-app` registration in Entra External ID |
| `apiScope` | `api://sms-app/access` |
| `apiBaseUrl` | empty in development; the API Management URL in Azure |
| `claims.subscription`, `claims.school` | claim names, if Entra emits them as `extension_<appId>_...` |

## Keep in sync

`src/auth/permissions.ts` must match `RolePermissions` in `common-service` and the matrix in
`.claude/docs/system-architecture-and-design.md` (section 3.3). `src/menu.ts` is section 3.4.

## Phase 1: pending profiles

Registering a student or staff member creates a profile with status `PENDING_LOGIN`. The operator then
creates the Entra account. **Export pending** on the Students / Staff pages downloads the CSV
(`email, firstName, lastName, role, subscriptionId, schoolId`) for the sms-ops script. On the person's
first sign-in the service links the profile to their account.

## Deploy (Azure Web App, Linux, Node)

```bash
npm run build      # then deploy dist/ to the Web App
```

Start command, so client-side routes work: `pm2 serve /home/site/wwwroot --no-daemon --spa`.
