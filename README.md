# QuantPulse

Multi-market quantitative trading analysis and signal-generation terminal for **Forex, Crypto, Stocks, Metals, and Indices** (signal generation only — never auto-executes trades).

## Project Structure

- **`web/`** — Standalone static web terminal (no Vite/React/Node build step required). Works on both **GitHub Pages** (project subpaths like `https://<username>.github.io/<repo>/`) and **Firebase Hosting**.
  - `index.html` — Live candlestick chart, ICT/SMC overlays (Order Blocks, FVGs, Liquidity Sweeps, BOS/CHoCH/MSS, Premium/Discount), Price Action + Trendline signals, Europe/Warsaw DST sessions, No-Trade Zone detection, 15m FVG setup, 8-TF matrix, 4H S/R, and risk calculator.
  - `manifest.webmanifest` — Relative-path PWA manifest for mobile Home Screen installability.
  - `404.html` — Subpath-safe fallback page.
  - `.nojekyll` — Prevents GitHub Pages from ignoring files via Jekyll.
- **`.github/workflows/deploy-pages.yml`** — GitHub Actions workflow that verifies JSON/JavaScript and deploys `./web` to GitHub Pages automatically.
- **`app/`** — Native Android app (Kotlin + Jetpack Compose, package `com.aistudio.quantpulse.vxrkmt`) connected to **Firebase Auth (Google Sign-In)**, **Cloud Firestore**, **App Check**, and **Gemini AI Logic**.
- **`backend/`** — Optional Python FastAPI server for extended ML/DL analysis.
- **`firebase.json` / `.firebaserc`** — Firebase Hosting + Firestore configuration for project `gen-lang-client-0149628015`.

## Important Security Rules

- **Never commit** `.env`, `backend/.env`, `local.properties`, `debug.keystore`, `debug.keystore.base64`, `*.jks`, or `*-debug.log` to a public GitHub repository. All of these are listed in `.gitignore`.
- The `web/` bundle contains **zero API keys, secrets, or passwords**. It fetches live public Binance Spot market data directly in the browser and stores preferences locally in `localStorage`.
- If you push the Android folder (`app/`) to a **public** repository, review whether you want `app/google-services.json` public. Firebase client config identifies your project/app and is guarded by App Check and Firestore Security Rules, but **never** commit signing keystores or service-account JSON keys.

## Live Website Deployment — GitHub Pages (Automatic)

Because the web terminal is pure static HTML/CSS/JS inside `web/`, **no Vite `base` config or build step is required**—all paths (`./manifest.webmanifest`, `./`) are relative and work on any GitHub Pages repository subpath.

### Option A: Publish from an Android Phone (No Termux, No PC)

1. Open **https://github.com** in Chrome on your phone and sign in (tap **⋮ → Desktop site** if the upload buttons are easier to reach).
2. Tap **+ → New repository**:
   - **Repository name:** e.g. `quantpulse`
   - Visibility: **Public** (required for free GitHub Pages)
   - Check **Add a README file** (or leave empty and upload `README.md`)
   - Tap **Create repository**.
3. Upload the **web files** into the repository:
   - Tap **Add file → Upload files**.
   - Upload these files from the `web/` folder into a `web/` path (or see the single-folder shortcut below):
     - `web/index.html`
     - `web/manifest.webmanifest`
     - `web/404.html`
     - `web/.nojekyll`
     - `README.md`
   - **Fastest phone shortcut (no workflow needed):** You can also upload `index.html`, `manifest.webmanifest`, `404.html`, and `.nojekyll` directly into the **root** of the repository, commit, then go to **Settings → Pages → Source: Deploy from a branch → Branch: `main` / `/ (root)` → Save**.
4. **If keeping files inside `web/` (with automatic GitHub Actions):**
   - Also create `.github/workflows/deploy-pages.yml` via **Add file → Create new file** (type `.github/workflows/deploy-pages.yml` as the filename and paste the workflow contents from this project).
   - Commit the file to `main`.
   - Go to **Settings → Pages → Build and deployment → Source: GitHub Actions**.
   - Open the **Actions** tab → select **Deploy QuantPulse Web to GitHub Pages** → wait ~30 seconds for the green checkmark (or tap **Run workflow** manually).
5. Your live website URL will appear in **Settings → Pages**:
   ```text
   https://<your-github-username>.github.io/<repo-name>/
   ```

### Option B: Deploy from a Computer (Git CLI)

```bash
git init
git add README.md web/ .github/workflows/deploy-pages.yml .gitignore
git commit -m "Deploy QuantPulse web terminal to GitHub Pages"
git branch -M main
git remote add origin https://github.com/<your-github-username>/<repo-name>.git
git push -u origin main
```

Then enable **Settings → Pages → Source: GitHub Actions**.

## Firebase Hosting (Alternative)

Firebase Hosting is already configured in `firebase.json` (`"public": "web"`) and `.firebaserc` (`gen-lang-client-0149628015`).

To deploy from a browser without Termux, upload `quantpulse-firebase-web.zip` to **Google Cloud Shell** (`https://shell.cloud.google.com`) and run:

```bash
unzip -o quantpulse-firebase-web.zip -d quantpulse-web && cd quantpulse-web
firebase deploy --only hosting --project gen-lang-client-0149628015
```

## Notes & Disclaimers

- **Web vs. Android:** The hosted GitHub Pages / Firebase Hosting site runs the standalone QuantPulse analysis dashboard using live public Binance Spot feeds and browser `localStorage`. Full Google Sign-In, Cloud Firestore sync, Room history, and Gemini AI Logic run inside the native Android app.
- **Educational / Informational Only:** Order Blocks, Fair Value Gaps, Liquidity Sweeps, and signals are algorithmic price-action interpretations—not financial advice and not verified institutional order flow. QuantPulse never executes trades automatically.
