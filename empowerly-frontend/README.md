# Empowerly frontend

React 19 and Vite. Public site, sign-up and sign-in, and the signed-in app for employees, HR and admins.

## Run it

```
npm install
npm run dev
```

Opens on http://localhost:5173. Keep that port: the backend only accepts live-call connections from it.

**With the real backend:** start the Spring Boot app on port 8080. To use another address, copy `.env.example` to `.env` and set `VITE_API_URL`.

**Without Java or MongoDB:** run `npm run mock` in a second terminal. It answers the same routes from memory with sample people, and prints the demo sign-ins when it starts. It is for local development only. Data resets when it stops.

## Where things are

| Folder | What it holds |
| --- | --- |
| `src/site` | Home, features, how it works, contact |
| `src/auth` | Sign in, two-step codes, sign up, email code, forgotten password |
| `src/app` | The signed-in app; one file per area in `pages` |
| `src/lib` | API calls, session, formatting |
| `src/ui` | Shared buttons, fields, tables, dialogs |
| `src/styles` | `base.css` (colours, type), `site.css`, `app.css` |
| `mock` | The stand-in backend |

`npm run build` writes the production site to `dist`.

## Roles

Sign-up always creates an employee. To make the first admin, put their email in the backend's `ADMIN_EMAILS` setting before they sign up. Admins then set everyone else's role on the People page.

## Password reset and two-step sign-in

Both are free. Reset codes go out through the same Brevo account as sign-up codes. Two-step sign-in uses any authenticator app (TOTP), so no text messages are sent.

People turn two-step sign-in on under **Your account** and get eight recovery codes. If someone loses both their phone and the codes, an admin can reset it on the People page.

App secrets are encrypted with a key made from the backend's `JWT_SECRET`. Changing that setting signs everyone out and makes existing authenticator and recovery codes unreadable, so an admin would have to reset two-step sign-in for each person who uses it.
