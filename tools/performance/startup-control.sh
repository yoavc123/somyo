#!/usr/bin/env bash
# Minimal debug activity to measure launch overhead on the same disposable device.
set -eu
tools="$ANDROID_HOME/build-tools/36.0.0"
android="$ANDROID_HOME/platforms/android-37.2/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"
cat >AndroidManifest.xml <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="app.somyo.startupcontrol">
    <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36" />
    <application android:debuggable="true" android:hardwareAccelerated="true" android:theme="@android:style/Theme.Material.Light.NoActionBar">
        <activity android:name=".MainActivity" android:launchMode="singleTop" android:exported="true"/>
    </application>
</manifest>
XML
cat >MainActivity.java <<'JAVA'
package app.somyo.startupcontrol;
public class MainActivity extends android.app.Activity {
    protected void onCreate(android.os.Bundle state) {
        android.util.Log.i("SomyoStartup", "activity " + android.os.SystemClock.elapsedRealtime());
        super.onCreate(state);
        android.widget.TextView label = new android.widget.TextView(this);
        label.setText("Control");
        setContentView(label);
        getWindow().getDecorView().getViewTreeObserver().registerFrameCommitCallback(
            () -> android.util.Log.i("SomyoStartup", "library-frame " + android.os.SystemClock.elapsedRealtime()));
    }
}
JAVA
javac --release 17 -cp "$android" -d . MainActivity.java
"$tools/d8" --min-api 29 --lib "$android" app/somyo/startupcontrol/MainActivity.class
"$tools/aapt2" link --manifest AndroidManifest.xml -I "$android" -o base.apk
zip -q base.apk classes.dex
"$tools/zipalign" 4 base.apk control.apk
keytool -genkeypair -alias android -dname CN=Control -keystore test.jks -keyalg RSA -storepass temporary -keypass temporary -validity 2
"$tools/apksigner" sign --ks test.jks --ks-pass pass:temporary control.apk
"$tools/apksigner" verify control.apk
adb install control.apk
