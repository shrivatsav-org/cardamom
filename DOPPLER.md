# Doppler Secrets Setup

This project uses [Doppler](https://www.doppler.com/) as the single source of truth for
secrets (keystores, signing keys, API tokens, env vars). No secrets are committed to git.

## One-time setup

1. Install the Doppler CLI:
   ```sh
   winget install Doppler.doppler
   # or: brew install dopplerhq/cli/doppler (macOS)
   ```
2. Authenticate:
   ```sh
   doppler login
   ```
3. Link this directory to the project (already configured via `doppler.yaml`):
   ```sh
   doppler setup
   ```
   Pick the `dev` config for local development (`stg`/`prd` for release builds).

## Running builds with secrets

Android (Gradle):
```sh
doppler run -- ./gradlew assembleRelease
```
Doppler injects `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`, `KEYSTORE_FILE` (if you
materialise the keystore) into the build. `build.gradle.kts` reads them via
`System.getenv(...)` with a `keystore.properties` fallback for offline work.

Materialise the keystore from Doppler (one-time per machine):
```sh
doppler secrets get KEYSTORE_BASE64 --plain | base64 -d > app/<store-file>.jks
```

Web (Astro / Next.js):
```sh
doppler run -- npm run dev
doppler run -- npm run build
```
Doppler injects all `.env` variables.

## Adding / rotating a secret

```sh
doppler secrets set NEW_SECRET 'value' --project <project> --config dev
# promote to stg/prd via the Doppler dashboard or:
doppler secrets set NEW_SECRET 'value' --project <project> --config prd
```

## Secrets stored in Doppler

See the Doppler dashboard for the full list. Key entries:
- `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`, `STORE_FILE`, `KEYSTORE_BASE64`
- (web) `BETTER_AUTH_SECRET`, `DATABASE_URL`, `DATABASE_AUTH_TOKEN`, `RESEND_API_KEY`,
  `PADDLE_*`, `LICENSE_SIGNING_PRIVATE_KEY`, `GITHUB_RELEASES_TOKEN`
- (cardamom worker) `PLAY_SERVICE_ACCOUNT_JSON`, `PLAY_PACKAGE_NAME`

## Never commit

- `keystore.properties`, `*.jks`, `*.pem`, `*.pk8`, `.env`, `.env.local`, `local.properties`
- These are listed in `.gitignore`. If a secret was ever committed, rotate it in Doppler
  and scrub git history (`git filter-repo`).
