#!/bin/bash
# Prova su Android simulato: installa, compila il profilo, avvia la guida e percorre la A5 verso Ivrea.
A=com.prezzicarburante.app.prova; O=foto; mkdir -p $O
foto(){ adb exec-out screencap -p > $O/$1.png; }
adb install -r OsservaCarburanti.apk
adb logcat -c
adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity; sleep 25; foto 1-benvenuto
adb shell am force-stop $A
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION POST_NOTIFICATIONS BLUETOOTH_CONNECT; do adb shell pm grant $A android.permission.$p || true; done
cat > osserva.xml <<'X'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="profilo">{&quot;alim&quot;:&quot;gasolio&quot;,&quot;litri&quot;:40,&quot;kmLitro&quot;:15,&quot;soglia&quot;:1}</string><string name="avvisi">{&quot;soglia&quot;:{&quot;regione&quot;:&quot;Piemonte&quot;,&quot;carburante&quot;:&quot;gasolio&quot;,&quot;prezzo&quot;:2.5},&quot;notizie&quot;:1}</string></map>
X
adb push osserva.xml /data/local/tmp/; adb shell "run-as $A sh -c 'mkdir -p shared_prefs; cat /data/local/tmp/osserva.xml > shared_prefs/osserva.xml'"
adb emu geo fix $(head -1 app/prove/a5_ivrea.txt)
adb shell am start -W -n $A/com.prezzicarburante.app.MainActivity --ez avvia true; sleep 15; foto 2-guida
W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); X=${W%x*}; Y=${W#*x}
( while true; do adb emu geo fix $(head -1 app/prove/a5_ivrea.txt) >/dev/null; sleep 2; done ) & G=$!
scorri(){ adb shell input swipe $((X/2)) $((Y*80/100)) $((X/2)) $((Y*25/100)) 400; sleep 2; }
foto 3-guida; scorri; foto 4-auto; scorri; foto 5-spese; scorri; sleep 8; foto 6-mappa
kill $G
adb shell input keyevent HOME
echo "== in viaggio, app in sottofondo"
n=0; while read -r p <&3; do adb emu geo fix $p > /dev/null; sleep 1.9; n=$((n+1)); [ $((n%15)) = 0 ] && { echo "-- punto $n"; adb shell dumpsys notification --noredact | grep -A60 "pkg=$A" | grep -E "android.(title|text)=" | sort -u; }; done 3< app/prove/a5_ivrea.txt
adb shell cmd statusbar expand-notifications; sleep 3; foto 7-notifiche; adb shell cmd statusbar collapse
echo "== lavoro giornaliero"; adb shell cmd jobscheduler run -f $A 1; sleep 12; adb shell dumpsys notification --noredact | grep -E "android.title=.*soglia" | sort -u
echo "== errori"; adb logcat -d | grep -E "FATAL|AndroidRuntime|chromium.*(CONSOLE|Uncaught)" | tail -40
