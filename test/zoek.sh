adb install -r "$1"
adb shell settings put secure enabled_accessibility_services nl.thuis.app/nl.thuis.app.HomeDienst
adb shell settings put secure accessibility_enabled 1
sleep 4
echo "== dienst"; adb shell dumpsys accessibility | grep -iE "Bound services|Enabled services|HomeDienst|filter" | head
echo "== invoer"; adb shell getevent -pl 2>/dev/null | grep -E "add device|name|HOME"
adb shell dumpsys input | grep -E "KeyLayoutFile|^    [0-9-]+: " | head -40
voor() { adb shell dumpsys window | grep mCurrentFocus; }
inst() { adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 4; voor; }
for k in KEY_HOMEPAGE KEY_HOME 172 102; do
  inst; echo "== emu $k"; timeout 4 adb shell getevent -ql > /tmp/ev.txt & sleep 1
  adb emu event send EV_KEY:$k:1; sleep .1; adb emu event send EV_KEY:$k:0; sleep 4; cat /tmp/ev.txt; voor
done
echo "== root"; adb root; sleep 3; adb wait-for-device; adb shell id
for d in $(adb shell getevent -pl | tr -d '\r' | awk '/add device/{d=$4} /KEY_HOME/{print d}' | sort -u); do
  for c in 102 172; do
    inst; echo "== sendevent $d $c"
    adb shell "sendevent $d 1 $c 1; sendevent $d 0 0 0; sleep 0.1; sendevent $d 1 $c 0; sendevent $d 0 0 0"; sleep 4; voor
  done
done
inst; echo "== input HOME, dan neemt de dienst over"; adb logcat -c; adb shell input keyevent HOME; sleep 5; voor
adb logcat -d | grep -iE "ActivityTaskManager|Background activity|thuis" | tail -30
