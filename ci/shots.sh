#!/bin/bash
# Bachat Mela 1.2 screenshots + end-to-end check on an Android 13 emulator (Pixel 2 profile, 1080x1920).
# Home with the real product photos, detail pages (with and without MRP), the Share → Bachat Mela flow while
# logged out and as a normal (non-admin) user. Registers a throwaway account through the UI, buys once while
# logged in, verifies the click document via Firestore REST, and deletes the account through the UI at the end.
# No withdrawals are ever submitted (the withdraw form is only validated and cancelled).
set -x
P=app.bachatmela.deals
A=$P/.MainActivity
K=AIzaSyB6MTLcQjQbn-m0EDXLjvWnPSeRw-IAWA4
RUN=${GITHUB_RUN_NUMBER:-0}.${GITHUB_RUN_ATTEMPT:-1}
EMAIL="bm.ci.${RUN}@example.com"
PASS="CiTest2026x"
mkdir -p shots
shot() { sleep ${2:-3}; adb exec-out screencap -p > shots/$1.png; }
crashcheck() { adb logcat -d -b crash > shots/crash_$1.txt 2>&1; }
go() { adb shell am start -W -n $A "$@"; }
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui_last.xml >/dev/null 2>&1; }
# tap the first node whose text / content-desc contains $1, or whose resource id is $1 when it starts with id:
tap() {
  dump
  python3 - "$1" <<'PY'
import re,subprocess,sys
s=open('shots/ui_last.xml',encoding='utf8').read()
lab=sys.argv[1]
for m in re.finditer(r'<node [^>]*?/?>',s):
    n=m.group(0)
    t=re.search(r' text="([^"]*)"',n); d=re.search(r'content-desc="([^"]*)"',n); r=re.search(r'resource-id="([^"]*)"',n)
    b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
    if not b: continue
    ok = (r and r.group(1).endswith('id/'+lab[3:])) if lab.startswith('id:') else ((t and lab in t.group(1)) or (d and lab in d.group(1)))
    if ok:
        x=(int(b.group(1))+int(b.group(3)))//2; y=(int(b.group(2))+int(b.group(4)))//2
        subprocess.call(['adb','shell','input','tap',str(x),str(y)]); print('tapped',lab,x,y); sys.exit(0)
print('NOT FOUND',lab); sys.exit(1)
PY
}
has() { dump; grep -q "$1" shots/ui_last.xml; }
waitfor() { for i in $(seq 1 ${2:-30}); do has "$1" && return 0; sleep 1; done; echo "TIMEOUT waiting for $1"; return 1; }
hidekb() { if adb shell dumpsys input_method | grep -q "mInputShown=true"; then adb shell input keyevent 4; sleep 1; fi; }
typein() { tap "id:$1"; sleep 1; adb shell input text "$2"; sleep 1; hidekb; }
tapscroll() { tap "$1" || { adb shell input swipe 540 1400 540 700 300; sleep 1; tap "$1"; }; }
upscroll() { adb shell input swipe 540 1500 540 500 400; sleep 2; }

adb install -r BachatMela_v1.2.apk
adb shell pm list packages | grep $P
adb shell dumpsys package $P | grep -E "versionName|versionCode|permission" > shots/dumpsys.txt
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1030
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 92 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e mobile show -e datatype 4g -e level 4
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
adb logcat -c

# ---- logged out: browsing never needs a login
go; sleep 25
adb shell am force-stop $P; sleep 1
go
shot 01_home 15
dump; python3 - <<'PY' > shots/home_order.txt
import re
s=open('shots/ui_last.xml',encoding='utf8').read()
stores=['Meesho','Amazon','Flipkart','Myntra','Ajio']
print('store badges top-to-bottom:',[t for t in re.findall(r' text="([^"]*)"',s) if t in stores])
PY
crashcheck 1
go --es tab home --es cat all --es store all --es list 1
shot 02_home_feed 6
go --es tab home --es list 0
go --es tab cats
shot 03_categories 4
upscroll
shot 03b_categories_by_store 1
go --es tab home --es deal bm101
shot 04_detail_meesho_no_mrp 8
adb shell input keyevent 4; sleep 1
go --es tab home --es deal bm114
shot 04b_detail_amazon_logged_out 8
tap "Buy on"; sleep 3
shot 05_buy_hint_logged_out 1
tap "अभी नहीं"; sleep 8
adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" > shots/buy_handoff_guest.txt
shot extra_store_opened_guest 2
adb shell input keyevent 4; sleep 1
crashcheck 2

# ---- Share → Bachat Mela while logged out: asks to log in first, keeps the link
adb shell cmd package query-activities -a android.intent.action.SEND -t text/plain > shots/share_targets.txt 2>&1
grep -c "app.bachatmela.deals/.AddDealActivity" shots/share_targets.txt >> shots/share_targets.txt
SHARE_TEXT="Check out this product on Amazon https://www.amazon.in/dp/B0FC2Y3XGV"
share() { adb shell "am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '$SHARE_TEXT' -n $P/.AddDealActivity"; }
share
shot 06a_share_logged_out 5
if has "पहले लॉगिन करें" && has "amazon.in/dp/B0FC2Y3XGV"; then echo "SHARE_LOGGED_OUT_OK (login asked, link kept)" > shots/share_check.txt; else echo "SHARE_LOGGED_OUT_FAIL" > shots/share_check.txt; fi
tap "id:b_submit"; sleep 3
shot 06b_share_login_screen 1
adb shell input keyevent 4; sleep 1
adb shell input keyevent 4; sleep 1
crashcheck share1

# ---- wallet asks for login; register through the UI
go --es tab wallet
shot 06_wallet_logged_out 4
tap "लॉगिन करें"; sleep 3
shot 07_login 1
tap "पासवर्ड भूल गए"; sleep 3
shot 08_forgot_password 1
adb shell input keyevent 4; sleep 2
tap "नया अकाउंट बनाएँ"; sleep 3
typein f_name "CI%sTester"
typein f_email "$EMAIL"
typein f_pass "$PASS"
shot 09_register_filled 1
tapscroll "id:b_submit"
waitfor "निकालने के लिए उपलब्ध" 40
shot 10_wallet 4
crashcheck 3
tap "पैसे निकालें"; sleep 3
typein f_amount "50"
typein f_upi "abc"
tap "अनुरोध भेजें"; sleep 2
shot 11_withdraw_validation 1
tap "रद्द करें"; sleep 1

# ---- Share as a normal (non-admin) user: polite "owner only" message
share
waitfor "सिर्फ़ मालिक डील जोड़ सकते हैं" 20
shot 06c_share_non_admin 2
if has "सिर्फ़ मालिक डील जोड़ सकते हैं"; then echo "SHARE_NON_ADMIN_OK" >> shots/share_check.txt; else echo "SHARE_NON_ADMIN_FAIL" >> shots/share_check.txt; fi
adb shell input keyevent 4; sleep 1
crashcheck share2

# ---- logged-in Buy creates clicks/{id}
go --es tab home --es deal bm114
shot 12_detail_logged_in 6
tap "Buy on"; sleep 10
adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" > shots/buy_handoff_logged_in.txt
shot extra_store_opened_logged_in 2
adb shell input keyevent 4; sleep 1
adb logcat -d -s BM_BUY BM_FB > shots/buy_log.txt
python3 - "$EMAIL" "$PASS" "$K" <<'PY' > shots/click_check.txt 2>&1
import json,sys,urllib.request
em,pw,k=sys.argv[1:4]
def post(u,b,t=None):
    r=urllib.request.Request(u,data=json.dumps(b).encode(),method='POST'); r.add_header('Content-Type','application/json')
    if t: r.add_header('Authorization','Bearer '+t)
    return json.loads(urllib.request.urlopen(r).read())
a=post('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key='+k,{'email':em,'password':pw,'returnSecureToken':True})
q={'structuredQuery':{'from':[{'collectionId':'clicks'}],'where':{'fieldFilter':{'field':{'fieldPath':'uid'},'op':'EQUAL','value':{'stringValue':a['localId']}}}}}
r=post('https://firestore.googleapis.com/v1/projects/bachat-mela/databases/(default)/documents:runQuery',q,a['idToken'])
docs=[x['document'] for x in r if 'document' in x]
print('uid',a['localId'],'clicks',len(docs))
for d in docs: print(d['name'].split('/')[-1],{k:list(v.values())[0] for k,v in d['fields'].items()})
print('CLICK_OK' if docs else 'CLICK_MISSING')
PY
cat shots/click_check.txt
go --es tab home --es page clicks
shot 13_my_clicks 8
go --es tab account
shot 14_account 8
if has "एडमिन"; then echo "ADMIN ENTRY VISIBLE (unexpected)" > shots/admin_check.txt; else echo "admin entry hidden for normal user: OK" > shots/admin_check.txt; fi
upscroll
shot 14b_account_bottom 1
go --es tab home --es page about
shot 15_about 4
go --es tab home --es page calc
shot 16_calculator 4
go --es tab home --es deal bm101; sleep 4; tap "सेव करें"; sleep 1
go --es tab home --es deal bm120; sleep 4; tap "सेव करें"; sleep 1
go --es tab favs --es recent 0
shot 17_favourites 4
crashcheck 4

# ---- delete the test account through the UI
go --es tab account; sleep 6
upscroll; upscroll
tapscroll "अकाउंट डिलीट करें"; sleep 2
typein f_pass "$PASS"
shot extra_delete_dialog 1
tap "हमेशा के लिए डिलीट करें"; sleep 10
shot 18_account_deleted 2
adb logcat -d -s BM_ACCOUNT > shots/delete_log.txt
python3 - "$EMAIL" "$PASS" "$K" <<'PY' > shots/delete_check.txt 2>&1
import json,sys,urllib.request
em,pw,k=sys.argv[1:4]
def post(u,b):
    r=urllib.request.Request(u,data=json.dumps(b).encode(),method='POST'); r.add_header('Content-Type','application/json')
    return json.loads(urllib.request.urlopen(r).read())
try:
    a=post('https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key='+k,{'email':em,'password':pw,'returnSecureToken':True})
    print('UI delete did not remove the account; deleting via REST')
    post('https://identitytoolkit.googleapis.com/v1/accounts:delete?key='+k,{'idToken':a['idToken']}); print('DELETED_VIA_REST')
except urllib.error.HTTPError as e:
    print('sign-in now fails:',e.code,e.read()[:200]); print('DELETED_OK')
PY
cat shots/delete_check.txt

# ---- offline
adb shell svc wifi disable; adb shell svc data disable; sleep 3
adb shell am force-stop $P; sleep 1
go
shot extra_offline 6
adb shell svc wifi enable; adb shell svc data enable
crashcheck 5
adb logcat -d > shots/logcat.txt 2>&1
adb logcat -d -s BM_DEALS > shots/deals_log.txt 2>&1
cat shots/share_check.txt
rm -f shots/ui_last.xml
ls -la shots
exit 0
