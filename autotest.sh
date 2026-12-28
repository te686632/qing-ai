#!/bin/bash
set -x
base64 -d qing-ai-app.apk.b64 > qing-ai-app.apk
ls -lh qing-ai-app.apk
adb install -r qing-ai-app.apk | tee install.txt
adb shell monkey -p com.qing.aiapp -c android.intent.category.LAUNCHER 1
sleep 6
adb exec-out screencap -p > qing-ai-home.png
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
adb pull /sdcard/ui.xml ui-home.xml || true
cat ui-home.xml 2>/dev/null | head -c 4000; echo
# tap input field: find EditText bounds via python, fallback bottom center
python3 - <<'PY' > tap.txt
import re
try:
    s=open('ui-home.xml').read()
    m=re.search(r'class="android.widget.EditText"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',s)
    if not m:
        m=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*class="android.widget.EditText"',s)
    if m:
        x=(int(m.group(1))+int(m.group(3)))//2; y=(int(m.group(2))+int(m.group(4)))//2
        print(x,y)
    else:
        print(450,2200)
except Exception:
    print(450,2200)
PY
read TX TY < tap.txt
adb shell input tap $TX $TY
sleep 2
adb shell input text "hello"
sleep 2
adb exec-out screencap -p > qing-ai-typed.png
adb shell uiautomator dump /sdcard/ui2.xml >/dev/null 2>&1 || true
adb pull /sdcard/ui2.xml ui-typed.xml || true
python3 - <<'PY' > send.txt
import re
try:
    s=open('ui-typed.xml').read()
    # find node with text containing send arrow or 发送
    for pat in [r'text="[^"]*(?:发送|➤|↑)[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', r'content-desc="[^"]*(?:发送|send)[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"']:
        m=re.search(pat,s,re.I)
        if m:
            print((int(m.group(1))+int(m.group(3)))//2,(int(m.group(2))+int(m.group(4)))//2); raise SystemExit
    print(980,2200)
except SystemExit:
    raise
except Exception:
    print(980,2200)
PY
read SX SY < send.txt
adb shell input tap $SX $SY
sleep 12
adb exec-out screencap -p > qing-ai-chat.png
adb shell uiautomator dump /sdcard/ui3.xml >/dev/null 2>&1 || true
adb pull /sdcard/ui3.xml ui-chat.xml || true
cat ui-chat.xml 2>/dev/null | head -c 6000; echo
adb shell dumpsys activity activities | grep -m1 -A2 com.qing.aiapp > activity.txt || true
adb logcat -d | grep -i -E "FATAL EXCEPTION|AndroidRuntime.*com.qing.aiapp" > crash-check.txt || echo "no crash found" > crash-check.txt
cat install.txt activity.txt crash-check.txt
ls -lh *.png
