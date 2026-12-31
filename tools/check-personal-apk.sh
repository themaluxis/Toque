#!/usr/bin/env bash
# Contrôles communs à la compilation locale et à la publication par tag.
set -euo pipefail
export LC_ALL=C
apk=${1:?Indiquer le chemin de l’APK}
tag=${2:?Indiquer le tag vX.Y.Z.N}
previous_code=${3:?Indiquer le code Android précédent}
bt="${ANDROID_HOME:?}/build-tools/34.0.0"
[[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]
[[ $previous_code =~ ^[0-9]+$ ]]
info=$("$bt/aapt" dump badging "$apk")
package=$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$info")
version=$(sed -n "s/^package: .*versionName='\([^']*\)'.*/\1/p" <<< "$info")
code=$(sed -n "s/^package: .*versionCode='\([0-9]*\)'.*/\1/p" <<< "$info")
echo "Paquet $package, version $version, code $code (précédent $previous_code)"
[[ $package == app.toque && v$version == "$tag" && $code -gt $previous_code ]]
grep -Fxq "sdkVersion:'23'" <<< "$info"
manifest=$("$bt/aapt" dump xmltree "$apk" AndroidManifest.xml)
grep -Eq 'android:vmSafeMode.*\)0x0$' <<< "$manifest"
if grep -Eq 'android:debuggable.*\)0xffffffff' <<< "$manifest"; then
    echo "APK de débogage refusé" >&2
    exit 1
fi
# La signature v1 est nécessaire sur Android 6. Même certificat que l'APK personnel initial.
certs=$("$bt/apksigner" verify --min-sdk-version 23 --verbose --print-certs "$apk")
grep -Fxq 'Verified using v1 scheme (JAR signing): true' <<< "$certs"
grep -Fxq 'Number of signers: 1' <<< "$certs"
grep -Fxq 'Signer #1 certificate SHA-256 digest: 41e69a019f92e2a78ec9c44e68a13ad8adc1293406b85a5616528e317822224c' <<< "$certs"
unzip -tq "$apk" toque-web.html
sha256sum "$apk"
