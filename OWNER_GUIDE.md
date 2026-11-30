# Bachat Mela — Malik (Owner) ke liye guide

App: **बचत मेला** (`app.bachatmela.deals`), version 1.2.

## 1. Khud ko admin kaise banayein (sirf ek baar)

1. Phone par app kholein → neeche **खाता (Account)** tab → apne email se **register / login** karein.
2. Account tab mein **UID** likha dikhega — uske saath wala **copy** button dabakar UID copy kar lein.
3. Computer par **Firebase console** kholein: https://console.firebase.google.com → project **bachat-mela** →
   **Firestore Database**.
4. **Start collection** (ya collection `admins` pehle se ho to usmein **Add document**):
   - Collection ID: `admins`
   - Document ID: apna copy kiya hua **UID** paste karein (bilkul wahi, koi space nahi)
   - Ek field daal dein, jaise `name` = `Mannu` (type string). Save karein.
5. App mein **logout karke dobara login** karein (ya Account tab ko refresh karein). Ab Account tab mein
   **एडमिन पैनल** aur **डील जोड़ें** dikhenge.

Dhyaan rahe: `admins` mein sirf apna UID rakhein. Jiska UID wahan hoga, woh deals jod/badal/hata sakta hai aur
cashback/withdrawal manage kar sakta hai.

Firestore rules mein `deals` ke liye ye hona chahiye: `allow read: if true; allow write: if isAdmin();`
(isAdmin = `exists(/databases/$(database)/documents/admins/$(request.auth.uid))`).

## 2. Share se deal kaise jodein (sabse aasaan tarika)

1. **Meesho / Amazon / Flipkart / Myntra / Ajio** ka app kholein aur product page par jaayein.
2. **Share** button dabayein → list mein **बचत मेला** chunein.
3. Bachat Mela ka **डील जोड़ें** page khulega, link bhar jaayega aur app khud **photo, naam aur daam** laane ki
   koshish karega.
4. Sab ek baar check karein: naam, daam (Price), MRP (pata ho to — warna khali chhod dein), store, category,
   cashback %, chhota vivran.
5. **डील सेव करें** dabayein. Deal turant sabke app mein uss store ke sabse upar dikhegi (store ka kram hamesha
   Meesho, Amazon, Flipkart, Myntra, Ajio rahega).

Agar login nahi hai to app pehle login maangega, login ke baad wahi link apne-aap bhar dega.
Koi aam user Share kare to use "सिर्फ़ मालिक डील जोड़ सकते हैं" dikhega.

Doosra tarika: product ka link copy karein → Bachat Mela → Account → **डील जोड़ें**. App poochega ki clipboard
wala link daalna hai — **हाँ, डालें** dabayein.

### Jab photo/daam apne-aap na aaye
Meesho aur Flipkart aksar apna page padhne nahi dete. Tab app Hindi mein bata dega. Kuch nahi bigadta:
- Naam aur daam khud likh dein.
- Photo ke liye: store app mein photo par **lamba dabayein → Copy image link**, phir **फ़ोटो लिंक पेस्ट करें**;
  ya product ka **screenshot** lekar **गैलरी से फ़ोटो चुनें** (app photo ko chhota karke save karta hai).
- MRP na pata ho to khali chhod dein — app sirf daam dikhayega (kata hua MRP ya "0% छूट" nahi aayega).

## 3. Deals badalna, band karna, hatana
Account → **एडमिन पैनल** → upar **डील्स** box:
- **बदलें** — koi bhi field badlein aur save karein.
- **बंद करें** — deal app se chhup jaati hai par delete nahi hoti (baad mein **चालू करें**).
- **डिलीट** — hamesha ke liye hata deti hai.

`deals/deals.json` (GitHub) wali 33 deals is list mein nahi aati; unhein badalne ke liye woh file edit karein.

## 4. Test data saaf karna (zaroori)
- Testing ke dauran bane **test withdrawal** requests ko admin panel mein hamesha **Reject** karein —
  inhein **kabhi pay na karein**. Note mein likh dein "test".
- Test ke liye jodi gayi deals ko **डिलीट** kar dein (ya kam se kam **बंद करें**).
- CI (GitHub) har build par `bm.ci.<number>@example.com` naam ka test account banata hai aur khud hi delete kar
  deta hai; uske `clicks` documents Firestore mein reh sakte hain — chahein to console se hata dein. CI kabhi
  withdrawal request nahi bhejta.
- Test cashback entries (agar aapne jodi hon) ko **rejected** kar dein.
