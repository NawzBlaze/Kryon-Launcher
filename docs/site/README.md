# Kryon Launcher — website

A professionally designed, multi-file static landing page for
[Kryon Launcher](https://github.com/NawzBlaze/Kryon-Launcher), ready for Cloudflare Pages.

## Structure

```
index.html              Markup + SEO metadata
styles/
  base.css              Design tokens, reset, typography, utilities, effects
  components.css        All UI components
  responsive.css        Breakpoints (loaded last)
app.js                  Tabs, tier switcher, mod toggles, reveal, nav, live version
app-review.js           Review form and screenshot previews
assets/
  kryon-logo.png        Favicon
  kryon-crystal.png     Transparent brand crystal
  og-cover.png          Social share image
  screenshots/          Real in-app screenshots from the upstream repo
.github/workflows/
  deploy.yml            Auto-deploy to Cloudflare Pages on every GitHub Release
tools/                  Optional image generators
functions/api/reviews.js  Rating + reviews API (Pages Function, KV)
functions/api/review-image.js  Serves attached screenshots from KV
functions/api/crash-reports.js Crash-report API for the Android launcher
LAUNCHER-API.md         Handoff docs + Kotlin example for the launcher AI
wrangler.toml           Cloudflare Pages config + KV binding
_headers                Security headers + cache rules
robots.txt, sitemap.xml SEO
```

No framework, no build step.

## Local preview

```powershell
cd "D:\Kryon Launcher Web"
python -m http.server 3000
```

Open **http://localhost:3000**.

## Cloudflare deploy

```powershell
npm install -g wrangler
wrangler login
wrangler pages deploy . --project-name=kryonlauncher --branch=main
```

Result: **https://kryonlauncher.pages.dev**

## Auto-deploy on new releases (GitHub Actions)

`.github/workflows/deploy.yml` re-deploys the site whenever a **GitHub Release is
published** (and supports manual runs via *workflow_dispatch*). Setup:

1. Push this folder to a GitHub repository.
2. Create a Cloudflare API token with **Cloudflare Pages → Edit** permission
   (dashboard → My Profile → API Tokens → Create Token → "Cloudflare Pages Edit").
3. In the repo: **Settings → Secrets and variables → Actions** and add:
   - `CLOUDFLARE_API_TOKEN` — the token from step 2
   - `CLOUDFLARE_ACCOUNT_ID` — cloudflare dashboard → account home → Account ID
4. Every new release now redeploys automatically; the Actions tab shows the run.

The page itself also fetches version / APK size / download URL live from the
GitHub Releases API at runtime, so visitors always see the **latest APK** even
between deploys.

> **Custom domains:** The site is live at `https://kryonlauncher.pages.dev/`. If you
> move it to a custom domain, update the canonical, `og:url`, `og:image`,
> `twitter:image` and sitemap URLs in `index.html`, `sitemap.xml` and `robots.txt`
> so they all point to the new domain.

Do **not** use `kryon.pages.dev` — that domain belongs to an unrelated business.

## Rating & reviews

The **Share your experience** section lets visitors publish a short review
(feedback, bug report, feature request or performance) with up to two
screenshots. There is no star rating. Reviews are shared between visitors
through a Pages Function at `/api/reviews` backed by the `DATA` KV namespace
under the key `kryon:reviews`. One device gets one review — submitting again
updates it. Screenshots are stored in KV and served by `/api/review-image`.
If the API is unavailable, submissions fall back to `localStorage`. The GitHub
issue button builds a prefilled issue from the current category and text.

Launcher crash reports are accepted by `/api/crash-reports` and protected by a
token. See **LAUNCHER-API.md** for the payload, Kotlin example and how to read
all reports.

## Notes

- Version, APK size and download link are fetched live from the GitHub Releases API.
- Real app screenshots come from the upstream repo's `docs/assets/screenshots/`.
- Content follows the upstream README: Vanilla/Fabric 1.13–1.21.x & 26.1–26.3, Android 8.0+, GPL-3.0.
