# Setting up Ledgerline

## 1. Install the app

1. On your phone, open the latest release of this repository and download `Ledgerline.apk`.
2. Open it. Android asks to allow installs from your browser or Files app the first time: allow it, then tap Install.
3. Open Ledgerline. It starts with sample data. Allow notifications so bill and budget alerts can reach you.

New builds install over the old one and keep your data.

## 2. Connect real banks (Plaid)

Plaid requires a server to hold its secret keys and the access tokens for your bank logins. Ledgerline's server is
one small file. It stores only those tokens (encrypted) and never stores transactions.

### Get Plaid keys

1. Sign up at https://dashboard.plaid.com/signup.
2. In the dashboard, open Developers → Keys and copy your `client_id` and the Sandbox secret.
3. Sandbox is free and uses test banks (username `user_good`, password `pass_good`). To link your real accounts,
   request Production access in the dashboard (Plaid reviews it; personal use is usually fine, and pricing is per
   connected account per month). For Production, also add `app.ledgerline` under Developers → API → Allowed Android
   package names so banks that use OAuth can send you back to the app.

### Run the server

Anywhere that runs Node 20+ or Docker and has HTTPS: a small VPS, Fly.io, Railway, Render, or a home server behind
Cloudflare Tunnel or Tailscale Funnel.

```bash
cd server
npm ci
export LEDGERLINE_APP_KEY="$(openssl rand -hex 24)"   # keep this; you'll type it into the app
export PLAID_CLIENT_ID=...
export PLAID_SECRET=...
export PLAID_ENV=sandbox                              # or production
npm start
```

Or with Docker:

```bash
docker build -t ledgerline-server server
docker run -d --name ledgerline -p 8787:8787 -v ledgerline-data:/data \
  -e LEDGERLINE_APP_KEY=... -e PLAID_CLIENT_ID=... -e PLAID_SECRET=... -e PLAID_ENV=production ledgerline-server
```

Put it behind HTTPS (for example `https://ledgerline.yourdomain.com`). Check `https://.../health` answers `{"ok":true}`.

Back up the server's `data/` folder (or Docker volume) and keep `LEDGERLINE_APP_KEY` the same: the token store is
encrypted with it.

### Connect the app

1. In Ledgerline: More → Settings and backup → Bank linking server. Enter the address and the app key. Save.
2. More → Accounts → + → Link with Plaid. Pick your bank and sign in. Accounts and transactions appear in a few seconds.
3. Ledgerline refreshes twice a day in the background, and whenever you tap refresh.

## 3. Back up

Settings → Backup → Back up now. Choose a password, then pick Google Drive (or any folder) in the file picker. To move
to a new phone, install Ledgerline there and use Restore with the same password.

## Building it yourself

Android Studio (latest), JDK 17. Open the project and run the `app` configuration, or `./gradlew :app:assembleRelease`.
`./gradlew :core:test` runs the money-logic tests. Signing for release builds comes from the `LEDGERLINE_KEYSTORE`,
`LEDGERLINE_KEYSTORE_PASSWORD` environment variables (CI reads them from repository secrets).
