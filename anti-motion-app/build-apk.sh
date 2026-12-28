#!/bin/bash
set -e
export JAVA_HOME=$HOME/workspace/tools/amazon-corretto-17.0.21.1.2-linux-x64
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android-sdk
BT=$SDK/build-tools/34.0.0
ANDROID_JAR=$SDK/platforms/android-34/android.jar
APP=$HOME/workspace/anti-motion-app
BUILD=$APP/build
rm -rf $BUILD && mkdir -p $BUILD/dex $BUILD/res/drawable $BUILD/res/drawable-nodpi $BUILD/res/mipmap-anydpi-v26 $BUILD/compiled
cp $APP/src/donate.jpg $BUILD/res/drawable-nodpi/donate.jpg
cat > $BUILD/AndroidManifest.xml <<'XML'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.qing.antimotion"
    android:versionCode="11"
    android:versionName="2.0">
    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="34" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_SPECIAL_USE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
    <application
        android:label="防晕车"
        android:icon="@drawable/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:theme="@android:style/Theme.Material.Light.NoActionBar"
        android:usesCleartextTraffic="true">
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service android:name=".OverlayService" android:exported="false"
            android:foregroundServiceType="specialUse">
            <property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"
                android:value="Anti motion sickness overlay flowers" />
        </service>
        <service android:name=".AntiMotionTileService" android:exported="true"
            android:label="防晕车"
            android:icon="@drawable/ic_launcher"
            android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">
            <intent-filter>
                <action android:name="android.service.quicksettings.action.QS_TILE" />
            </intent-filter>
            <meta-data android:name="android.service.quicksettings.ACTIVE_TILE"
                android:value="true" />
        </service>
        <provider android:name=".ApkProvider"
            android:authorities="com.qing.antimotion.apkprovider"
            android:exported="false"
            android:grantUriPermissions="true" />
    </application>
</manifest>
XML
echo "== kotlinc =="
$HOME/workspace/tools/kotlinc/bin/kotlinc -classpath $ANDROID_JAR -include-runtime -d $BUILD/classes.jar $APP/src/MainActivity.kt
echo "== d8 =="
$BT/d8 --lib $ANDROID_JAR --min-api 24 --output $BUILD/dex $BUILD/classes.jar
# 小花图标
cat > $BUILD/res/drawable/ic_launcher_background.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#6EE7B7" android:pathData="M0,0h108v108h-108z"/>
</vector>
VXML
cat > $BUILD/res/drawable/ic_launcher_foreground.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#F472B6" android:pathData="M54,22a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#FACC15" android:pathData="M84,44a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#A78BFA" android:pathData="M73,79a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#60A5FA" android:pathData="M35,79a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#34D399" android:pathData="M24,44a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#FFC107" android:pathData="M54,42a12,12 0,1 0,0.01 0z"/>
</vector>
VXML
cat > $BUILD/res/mipmap-anydpi-v26/ic_launcher_round.xml <<'VXML'
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background"/>
    <foreground android:drawable="@drawable/ic_launcher_foreground"/>
</adaptive-icon>
VXML
cat > $BUILD/res/drawable/ic_launcher.xml <<'VXML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#6EE7B7" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#F472B6" android:pathData="M54,22a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#FACC15" android:pathData="M84,44a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#A78BFA" android:pathData="M73,79a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#60A5FA" android:pathData="M35,79a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#34D399" android:pathData="M24,44a14,14 0,1 0,0.01 0z"/>
    <path android:fillColor="#FFC107" android:pathData="M54,42a12,12 0,1 0,0.01 0z"/>
</vector>
VXML
$BT/aapt2 compile --dir $BUILD/res -o $BUILD/compiled/res.zip
$BT/aapt2 link -o $BUILD/unsigned.apk -I $ANDROID_JAR --manifest $BUILD/AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34 --version-code 11 --version-name 2.0 $BUILD/compiled/res.zip
cd $BUILD/dex && zip -q $BUILD/unsigned.apk classes.dex
$BT/zipalign -f 4 $BUILD/unsigned.apk $BUILD/aligned.apk
if [ ! -f $APP/debug.keystore ]; then
  if [ -f $HOME/workspace/qing-ai-app/debug.keystore ]; then cp $HOME/workspace/qing-ai-app/debug.keystore $APP/debug.keystore;
  else keytool -genkeypair -keystore $APP/debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1; fi
fi
mkdir -p $HOME/workspace/your_files
$BT/apksigner sign --ks $APP/debug.keystore --ks-pass pass:android --key-pass pass:android --out $HOME/workspace/your_files/fang-yun-che-2.0.apk $BUILD/aligned.apk
echo "== verify =="
$BT/apksigner verify --verbose $HOME/workspace/your_files/fang-yun-che-2.0.apk
$BT/aapt dump badging $HOME/workspace/your_files/fang-yun-che-2.0.apk | head -8
cp $HOME/workspace/your_files/fang-yun-che-2.0.apk $HOME/workspace/your_files/fang-yun-che.apk
ls -lh $HOME/workspace/your_files/fang-yun-che-2.0.apk
