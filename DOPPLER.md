# Doppler Secrets Setup

This project uses [Doppler](https://www.doppler.com/) for local development and release-signing secrets.
No secrets are committed to git. GitHub Actions currently reads its CI signing credentials from GitHub Actions Secrets.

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

## Running release builds with secrets

On Windows, run release builds through the wrapper. It materializes `KEYSTORE_BASE64` into a uniquely named file in the OS temp directory, passes its path to Gradle, and removes it when the build exits:

```powershell
doppler run -- powershell -NoProfile -ExecutionPolicy Bypass -File scripts/doppler-gradle.ps1 dist
# For the release App Bundle, run separately:
doppler run -- powershell -NoProfile -ExecutionPolicy Bypass -File scripts/doppler-gradle.ps1 distBundle
```

The wrapper requires `KEYSTORE_BASE64`; Doppler also injects `KEYSTORE_PASSWORD`, `KEY_PASSWORD`, `KEY_ALIAS`, and `STORE_FILE`. Gradle reads signing credentials only from environment variables; it no longer reads `keystore.properties`.

For debug builds, no signing secret is needed:

```powershell
.\gradlew.bat assembleDebug
```

Do not run a release task directly with Gradle unless you have already supplied a valid `KEYSTORE_FILE` path and signing credentials in the environment.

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

## Local and CI files

- Never commit `keystore.properties`, `*.jks`, `*.keystore`, `*.pem`, `*.pk8`, `.env`, or `.env.local`.
- `local.properties` is ignored because it contains the machine-specific Android SDK path; it is not a Doppler secret and is needed by local Android builds.
- Local release builds should use `scripts/doppler-gradle.ps1`; it keeps the decoded keystore in the OS temp directory and removes it afterward.
- If a secret was ever committed, rotate it in Doppler and scrub git history (`git filter-repo`).
