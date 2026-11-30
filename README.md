# Bachat Mela (बचत मेला)

Hindi-first native Android deal finder with a cashback wallet (package `app.bachatmela.deals`, v1.2 / versionCode 3).
Plain Java, no third-party libraries. Accounts and wallet data use Firebase (project `bachat-mela`, Firestore in
asia-south1) over REST — see `Fb.java`.

## Deals
Two sources, merged by `DealRepo`:

1. **Owner's deals in Firestore** — collection `deals`, added in the app (Admin → "+ डील जोड़ें", or a store app's
   Share → बचत मेला). Read publicly with the API key (rule `deals: read: true, write: isAdmin()`), cached on the
   device for offline. Fields: title, store, category, price, mrp (0 = unknown), cashbackPercent, image (URL),
   imageData (base64 JPEG from the gallery, ≤300 KB), link, description, active, sample, createdAt, updatedAt.
   `PERMISSION_DENIED` (rules not published) is ignored quietly — the JSON deals still show.
2. **`deals/deals.json`** on this branch, fetched at startup
   (`https://raw.githubusercontent.com/mannukumarbank222-cmd/rang-one/bachat-mela/deals/deals.json`), cached,
   with a bundled copy in `app/src/main/assets/deals.json`. Edit it to change deals — no app update needed.
   Pushing only `deals/**` does not rebuild the app. v1.2 ships 33 real products with real store photos
   (ids bm101–bm133: Meesho 11, Amazon 8, Flipkart 7, Myntra 4, Ajio 3).
   Fields: id, title, store, category (fashion | electronics | home | beauty | books_toys), mrp, price,
   cashbackPercent, image, link, description, optional `active` (false hides it) and `sample` (true = placeholder).

Rules: store order everywhere is Meesho, Amazon, Flipkart, Myntra, Ajio (`Cats.STORES`). Within each store the
active Firestore deals come first (newest first), then the JSON deals; a JSON deal whose link the owner re-added
is dropped. Rows with `"sample": true` are hidden as soon as any real deal exists. When `mrp` is 0 or not above
the price, cards and the detail page show the price only (no strike-through, no "% छूट").

## Adding a deal in the app (owner)
- `AddDealActivity` handles `ACTION_SEND text/plain`: Share a product from the Meesho / Amazon / Flipkart / Myntra /
  Ajio app → बचत मेला. The first URL in the shared text is filled in and fetched. Not logged in → asks to log in,
  then continues. Logged in but not in `admins/` → "सिर्फ़ मालिक डील जोड़ सकते हैं".
- Opening the screen normally offers a product link found on the clipboard.
- `Extractor.java` (pure Java, JVM-tested) follows short links, detects the store by domain and reads
  og:/twitter: meta, JSON-LD Product, Amazon's productTitle / data-old-hires / mainImage data-a-hires /
  a-price-whole after corePrice / M.R.P., and Flipkart's `₹<!-- -->4,490` text. Meesho and Flipkart often block
  it (403/429 bot walls); the screen then says so in Hindi and the owner pastes an image link or picks a gallery
  photo (resized to ~600 px, JPEG 75, <300 KB, saved as imageData).
- The Admin page lists the Firestore deals with बदलें (edit), बंद करें / चालू करें (active) and डिलीट.

## Images
`ImageLoader` (memory + disk cache, no libraries) handles `data:` URIs, follows redirects by hand, and sends a
browser User-Agent, `Accept: image/webp,image/jpeg,image/png,*/*` (no AVIF — Ajio's CDN sends AVIF otherwise) and
the store's Referer.

## `{subid}` — tracking which user bought
When a logged-in user taps Buy, the app first writes `clicks/{clickId}` (uid, email, deal, store, price,
cashbackPercent, time), then opens the link with every `{subid}` replaced by that click id
(logged out: `guest`; shared links: `share`). Put `{subid}` where your affiliate network expects a sub-id, e.g.

- EarnKaro / ekaro links: `https://ekaro.in/enkr2020XXXX?subid={subid}` (use the parameter name EarnKaro shows)
- Cuelinks: `https://linksredirect.com/?cid=XXXX&source=linkkit&url=...&subid={subid}`

The network's conversion report then shows the click id → match it to `clicks/{id}` to find the user, and add
their cashback in the in-app admin screen.

## Opening the store
Buy uses `ACTION_VIEW` on the https link. If the store's app is installed (com.meesho.supply,
in.amazon.mShop.android.shopping, com.flipkart.android, com.myntra.android, com.ril.ajio — declared in
`<queries>`), the intent is pinned to it; if that app does not take the link (for example an affiliate short
link on another domain) it falls back to the normal browser intent. Logcat tag `BM_BUY` logs the final URL.

## Firestore data
- `users/{uid}`: name, email, upiId, referralCode, referredBy?, createdAt (self only)
- `clicks/{id}`: created by the user with their own uid; readable by self/admin
- `cashback/{id}`: uid, email, amount, store, note, status pending|confirmed|rejected — written by admin only
- `withdrawals/{id}`: uid, email, amount, upiId, status (user creates `pending`; admin sets paid|rejected + note)
- `admins/{uid}`: exists = that user sees the admin screen and may write `deals/*`
- `deals/{id}`: owner's deals (see above) — public read, admin write
- Wallet: available = confirmed − paid − pending withdrawals (minimum withdrawal ₹100), computed on the device.

## CI
`.github/workflows/bachat-mela.yml`:
- `extractor-test`: compiles `Extractor.java` + `ci/extractor/ExtractorCheck.java` with plain `javac` and runs it
  against local HTML fixtures served on 127.0.0.1 by `ci/extractor/server.py` (short-link redirects, Amazon desktop
  and mobile, Flipkart, Myntra og/JSON-LD, Ajio JSON-LD, an Akamai-style 403).
- `build`: signed release APK (bharosa key).
- `shots`: `ci/shots.sh` on an API 33 emulator — home with real photos, detail pages (with and without MRP), the
  Share flow logged out and as a non-admin, then registers `bm.ci.<run>@example.com`, buys once, verifies the
  click via REST and deletes the account. It never submits a withdrawal.
- `release`: tag `bachat-mela-v1.2-build-N` (not marked latest) with the APK, screenshots.zip and the test log.

Owner instructions in Roman Hindi: `OWNER_GUIDE.md`.
