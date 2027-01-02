#!/bin/bash
# Prova su Android simulato: installa, compila il profilo, avvia la guida e percorre la A5 verso Ivrea.
A=com.prezzicarburante.app.prova; O=foto; mkdir -p $O
foto(){ adb exec-out screencap -p > $O/$1.png; }
cima(){ adb shell dumpsys activity activities < /dev/null | grep -m1 -E "topResumedActivity|mResumedActivity" | tr -d '\r'; }
tocca(){ adb shell uiautomator dump /sdcard/u.xml < /dev/null > /dev/null 2>&1; B=$(adb shell cat /sdcard/u.xml < /dev/null | grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+' | tr '\n' ' '); set -- "$1" $B; if [ -n "${5:-}" ]; then adb shell input tap $((($2+$4)/2)) $((($3+$5)/2)) < /dev/null; echo "toccato: $1"; else echo "non trovato: $1"; fi; }
accetta(){ echo "sopra a tutto: $(cima)"; tocca "Close app"; sleep 1; foto $1-domanda; tocca "Sì, portami"; sleep 2; foto $1-saluto; sleep 11; echo "dopo il sì: $(cima)"; adb shell dumpsys activity activities < /dev/null | grep -oE "dat=(google|geo|https)[^ ]*" | sort -u | head -3; foto $1-navigatore; adb shell input keyevent HOME < /dev/null; }
adb install -r OsservaCarburanti.apk
adb logcat -c
adb shell settings put global hide_error_dialogs 1
adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity; sleep 25; foto 1-benvenuto
adb shell am force-stop $A
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION POST_NOTIFICATIONS BLUETOOTH_CONNECT RECORD_AUDIO; do adb shell pm grant $A android.permission.$p || true; done
adb shell appops set $A SYSTEM_ALERT_WINDOW allow
cat > osserva.xml <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="profilo">{&quot;alim&quot;:&quot;gasolio&quot;,&quot;litri&quot;:40,&quot;kmLitro&quot;:15,&quot;cent&quot;:3}</string><string name="avvisi">{&quot;soglia&quot;:{&quot;regione&quot;:&quot;Piemonte&quot;,&quot;carburante&quot;:&quot;gasolio&quot;,&quot;prezzo&quot;:2.5},&quot;notizie&quot;:1}</string></map>
X
adb push osserva.xml /data/local/tmp/; adb shell "run-as $A sh -c 'mkdir -p shared_prefs; cat /data/local/tmp/osserva.xml > shared_prefs/osserva.xml'"
adb emu geo fix $(head -1 app/prove/a5_ivrea.txt)
adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity --ez avvia true; sleep 12; accetta 2; adb shell am force-stop $A; sed "s/&quot;cent/\&quot;allaPartenza\&quot;:false,\&quot;cent/" osserva.xml > v.xml; adb push v.xml /data/local/tmp/; adb shell "run-as $A sh -c 'cat /data/local/tmp/v.xml > shared_prefs/osserva.xml'"; adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity --ez avvia true; sleep 12
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); X=${W%x*}; Y=${W#*x}
( while true; do adb emu geo fix $(head -1 app/prove/a5_ivrea.txt) >/dev/null; sleep 2; done ) & G=$!
scorri(){ adb shell input swipe $((X/2)) $((Y*80/100)) $((X/2)) $((Y*25/100)) 400; sleep 2; }
foto 3-guida; scorri; foto 4-auto; scorri; foto 5-spese; scorri; sleep 8; foto 6-mappa
kill $G
adb shell input keyevent HOME
FATTO=; echo "== in viaggio, app in sottofondo"
n=0; while read -r p <&3; do adb emu geo fix $p > /dev/null; sleep 1.9; n=$((n+1)); if [ -z "$FATTO" ] && [ $((n%2)) = 0 ] && cima | grep -q Conferma; then FATTO=1; echo "-- domanda al punto $n"; accetta 5; fi
[ $((n%15)) = 0 ] && { echo "-- punto $n"; adb shell dumpsys notification --noredact | grep -A60 "pkg=$A" | grep -E "android.(title|text)=" | sort -u; }; done 3< app/prove/a5_ivrea.txt
adb shell cmd statusbar expand-notifications; sleep 3; foto 7-notifiche; adb shell cmd statusbar collapse
echo "== lavoro giornaliero"; adb shell cmd jobscheduler run -f $A 1; sleep 12; adb shell dumpsys notification --noredact | grep -E "android.title=.*soglia" | sort -u
echo "== elettrica"; adb shell am force-stop $A; adb shell cmd notification cancel-all 2>/dev/null
sed 's/gasolio&quot;,&quot;litri/elettrica\&quot;,\&quot;litri/' osserva.xml > e.xml; grep -o 'alim[^,]*' e.xml; adb push e.xml /data/local/tmp/ >/dev/null; adb shell "run-as $A sh -c 'cat /data/local/tmp/e.xml > shared_prefs/osserva.xml'"
adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity --ez avvia true >/dev/null
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do adb emu geo fix $(sed -n "$((60+i))p" app/prove/a5_ivrea.txt) >/dev/null; sleep 2; done
adb shell dumpsys notification --noredact | grep -A60 "pkg=$A" | grep -E "android.(title|text)=" | sort -u; foto 8-elettrica
scorri; scorri; sleep 8; foto 9-colonnine
echo "== errori"; adb logcat -d | grep -E "FATAL|AndroidRuntime|chromium.*(CONSOLE|Uncaught)" | tail -40
