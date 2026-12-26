#!/bin/bash
set -e
export JAVA_HOME=$HOME/workspace/tools/amazon-corretto-17.0.21.1.2-linux-x64
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
SRC=$HOME/workspace/qing-ai-app/android/app/src/main/java/com/qing/aiassistant/MainActivity.kt
BUILD=$HOME/workspace/qing-ai-app/android-build
rm -rf $BUILD && mkdir -p $BUILD/src $BUILD/dex
sed -e 's/^package com.qing.aiassistant/package com.qing.aiapp/' $SRC > $BUILD/src/MainActivity.kt
grep -n "package\|BACKEND_URL =" $BUILD/src/MainActivity.kt
cat > $BUILD/AndroidManifest.xml <<'XML'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.qing.aiapp"
    android:versionCode="10"
    android:versionName="10.0">
    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="34" />
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <application
        android:label="Qing AI 助手"
        android:icon="@drawable/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:theme="@android:style/Theme.Material.Light.NoActionBar"
        android:usesCleartextTraffic="true">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
XML
echo "== kotlinc =="
$HOME/workspace/tools/kotlinc/bin/kotlinc -classpath $ANDROID_JAR -include-runtime -d $BUILD/classes.jar $BUILD/src/MainActivity.kt
ls -lh $BUILD/classes.jar
echo "== d8 =="
$BT/d8 --lib $ANDROID_JAR --min-api 24 --output $BUILD/dex $BUILD/classes.jar
ls -lh $BUILD/dex/
mkdir -p $BUILD/res/drawable $BUILD/res/mipmap-anydpi-v26 $BUILD/compiled
# 专属 LOGO：Q + 玻璃对话气泡，蓝紫粉渐变底（与预览图 qing-ai-logo.png 同造型）
cat > $BUILD/res/drawable/ic_launcher_background.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#6366F1" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#38BDF8" android:fillAlpha="0.75"
        android:pathData="M18,-32a42,42 0,1 0,0.01 0z"/>
    <path android:fillColor="#EC4899" android:fillAlpha="0.70"
        android:pathData="M96,66a46,46 0,1 0,0.01 0z"/>
    <path android:fillColor="#A855F7" android:fillAlpha="0.55"
        android:pathData="M104,8a34,34 0,1 0,0.01 0z"/>
</vector>
VXML
cat > $BUILD/res/drawable/ic_launcher_foreground.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <!-- 玻璃对话气泡 -->
    <path android:fillColor="#FFFFFF" android:fillAlpha="0.96"
        android:pathData="M34,27h40a13,13 0,0 1,13 13v17a13,13 0,0 1,-13 13H50L36,83v-13h-2a13,13 0,0 1,-13 -13V40a13,13 0,0 1,13 -13z"/>
    <!-- Q 圆环 -->
    <path android:fillColor="#7C3AED" android:fillType="evenOdd"
        android:pathData="M54,34a14,14 0,1 0,0.01 0zM54,41.5a6.5,6.5 0,1 1,-0.01 0z"/>
    <!-- Q 尾巴 -->
    <path android:strokeColor="#DB2777" android:strokeWidth="7"
        android:strokeLineCap="round"
        android:pathData="M61,55 L70,64"/>
    <!-- 玻璃高光 -->
    <path android:fillColor="#FFFFFF" android:fillAlpha="0.35"
        android:pathData="M38,24a20,10 0,1 0,0.01 0z"/>
</vector>
VXML
cat > $BUILD/res/mipmap-anydpi-v26/ic_launcher_round.xml <<'VXML'
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background"/>
    <foreground android:drawable="@drawable/ic_launcher_foreground"/>
</adaptive-icon>
VXML
# API<26 兜底图标：整幅矢量版
cat > $BUILD/res/drawable/ic_launcher.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#6366F1" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#38BDF8" android:fillAlpha="0.75"
        android:pathData="M18,-32a42,42 0,1 0,0.01 0z"/>
    <path android:fillColor="#EC4899" android:fillAlpha="0.70"
        android:pathData="M96,66a46,46 0,1 0,0.01 0z"/>
    <path android:fillColor="#FFFFFF" android:fillAlpha="0.96"
        android:pathData="M30,24h48a14,14 0,0 1,14 14v20a14,14 0,0 1,-14 14H54L38,88v-16h-8a14,14 0,0 1,-14 -14V38a14,14 0,0 1,14 -14z"/>
    <path android:fillColor="#7C3AED" android:fillType="evenOdd"
        android:pathData="M54,32a15,15 0,1 0,0.01 0zM54,40a7,7 0,1 1,-0.01 0z"/>
    <path android:strokeColor="#DB2777" android:strokeWidth="7.5"
        android:strokeLineCap="round"
        android:pathData="M62,54 L72,64"/>
</vector>
VXML
$BT/aapt2 compile --dir $BUILD/res -o $BUILD/compiled/res.zip
echo "== aapt2 link =="
$BT/aapt2 link -o $BUILD/unsigned.apk -I $ANDROID_JAR --manifest $BUILD/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34 --version-code 10 --version-name 10.0 $BUILD/compiled/res.zip
cd $BUILD/dex && zip -q $BUILD/unsigned.apk classes.dex
$BT/zipalign -f 4 $BUILD/unsigned.apk $BUILD/aligned.apk
echo "== keystore + sign =="
if [ ! -f $HOME/workspace/qing-ai-app/debug.keystore ]; then
  keytool -genkeypair -keystore $HOME/workspace/qing-ai-app/debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
mkdir -p $HOME/workspace/your_files
$BT/apksigner sign --ks $HOME/workspace/qing-ai-app/debug.keystore --ks-pass pass:android --key-pass pass:android --out $HOME/workspace/your_files/qing-ai-app.apk $BUILD/aligned.apk
echo "== verify =="
$BT/apksigner verify --verbose $HOME/workspace/your_files/qing-ai-app.apk
$BT/aapt dump badging $HOME/workspace/your_files/qing-ai-app.apk | head -8
ls -lh $HOME/workspace/your_files/qing-ai-app.apk
