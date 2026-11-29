# Bachat Mela (बचत मेला)

Hindi-first native Android deal finder with a cashback wallet (package `app.bachatmela.deals`, v1.1 / versionCode 2).
Plain Java, no third-party libraries. Accounts and wallet data use Firebase (project `bachat-mela`, Firestore in
asia-south1) over REST — see `Fb.java`.

## Deals
- `deals/deals.json` on this branch is fetched by the app at startup
  (`https://raw.githubusercontent.com/mannukumarbank222-cmd/rang-one/bachat-mela/deals/deals.json`), cached,
  with a bundled copy in `app/src/main/assets/deals.json` as fallback. Edit `deals/deals.json` to change deals —
  no app update needed. Pushing only `deals/**` does not rebuild the app.
- Fields: id, title, store (Meesho | Amazon | Flipkart | Myntra | Ajio), category
  (fashion | electronics | home | beauty | books_toys), mrp, price, cashbackPercent, image, link, description.
- Store order everywhere is Meesho, Amazon, Flipkart, Myntra, Ajio (`Cats.STORES`); the home list is sorted by it.
- Sample photos live in `deals/img/` (generated placeholders marked "SAMPLE PHOTO"). Replace `image` with the
  affiliate feed's product photo URL when you have it.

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
- `admins/{uid}`: exists = that user sees the admin screen
- Wallet: available = confirmed − paid − pending withdrawals (minimum withdrawal ₹100), computed on the device.

## CI
`.github/workflows/bachat-mela.yml` builds a signed release APK, runs `ci/shots.sh` on an API 33 emulator
(registers `bm.ci.<run>@example.com` through the UI, buys once, verifies the click via REST, deletes the account),
and publishes a release tagged `bachat-mela-v1.1-build-N` (not marked latest).
