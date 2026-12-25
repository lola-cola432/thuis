#!/usr/bin/env bash
# Maakt een piepkleine app zonder code. De nep-tv test daarmee het installeren.
set -euo pipefail
uit=$(realpath -m "$1")
sdk=${ANDROID_HOME:-/opt/android-sdk}
bt=$(ls -d "$sdk"/build-tools/* | sort -V | tail -1)
platform=$(ls -d "$sdk"/platforms/android-[0-9]* | sort -V | tail -1)
map=$(mktemp -d)
cat > "$map/AndroidManifest.xml" <<'X'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="nl.thuis.proef"
    android:versionCode="1" android:versionName="1.0">
    <uses-sdk android:minSdkVersion="28" android:targetSdkVersion="34" />
    <application android:label="Proefapp" android:hasCode="false">
        <activity android:name="android.app.Activity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
X
"$bt/aapt2" link -o "$map/los.apk" -I "$platform/android.jar" --manifest "$map/AndroidManifest.xml"
"$bt/zipalign" -f 4 "$map/los.apk" "$map/recht.apk"
keytool -genkeypair -keystore "$map/k.p12" -storetype PKCS12 -storepass wegwerp -alias a -dname CN=proef -keyalg RSA -validity 30 2>/dev/null
"$bt/apksigner" sign --ks "$map/k.p12" --ks-pass pass:wegwerp --out "$uit" "$map/recht.apk"
