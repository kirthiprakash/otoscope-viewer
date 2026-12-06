# Otoscope Viewer

An alternative to the vendor-provided APK for compatible Wi-Fi otoscope cameras,
with source code you can inspect and build yourself. View live video and save
photos locally.

**Why location permission?** Android requires location access and the phone's
Location switch to scan nearby Wi-Fi networks. The app uses this to find your
camera; it does not request GPS coordinates or upload scan results.

## Download and install

Open the [GitHub Releases page](../../releases) and download the APK under
**Assets**, or use the direct [Otoscope Viewer 0.2 APK download](../../releases/download/v0.2/otoscope-viewer-v0.2.apk).
Download the APK to an Android phone and open it, allowing installation from
your chosen browser or file manager if Android asks. Android **10 or newer**
is required. [SHA-256 checksum](../../releases/download/v0.2/SHA256SUMS.txt).

Prebuilt APKs are hosted as **GitHub Release assets**, not GitHub Packages.
The `releases/` directory also retains the tested APK and checksum in the source
tree. Publishing a version tag uploads those existing files after verifying the
checksum; it does not rebuild the APK or expose a signing key.

You can also install over USB with Android Platform Tools:

```powershell
adb install -r .\releases\otoscope-viewer-v0.2.apk
```

## Use

1. Open **Camera settings**, enter the exact Wi-Fi network name printed for your
   camera, and enable **Connect automatically while viewer is open**. No network
   name is built into this app. The name is saved only in private app settings.
2. Allow precise location when asked. Android requires this permission and the
   phone's Location switch for Wi-Fi scanning. The app does not request location
   coordinates or send scan results anywhere.
3. Turn on the camera. Approve Android's camera-network connection prompt the
   first time. Android can remember approval for this particular app/access point.
4. Leave the viewer open. It detects the configured open camera network, requests
   the local connection, and starts live video automatically.
5. When the camera goes away or stops delivering frames for seven seconds, the
   app releases its camera request. Android then manages returning to the normal
   network. The app does not read or rewrite your saved home Wi-Fi credentials.

Wi-Fi scans are requested at most once every 35 seconds; Android may throttle
scans further. Detection is therefore not instantaneous. Only fresh scan results
for the exact configured network can trigger a request. This version supports
open camera Wi-Fi networks with the video protocol documented in `PROTOCOL.md`.

**Connect camera** resumes detection after a manual pause or declined request.
**Disconnect** pauses automatic requests until you explicitly reconnect or reopen
this app. Denied/unavailable connection prompts do not repeat automatically.
Leaving the app stops streaming, scanning and the local network request; it does
not monitor or open itself in the background. A floating Android approval dialog
can pause the activity without stopping its pending connection request.

Use **Rotate** and **Mirror** to adjust the image and saved photos. **Save photo**
writes to **Pictures/Otoscope** in the gallery. **Demo** runs a simulated camera
entirely on the phone using localhost UDP, with Wi-Fi off if desired. Demo photo
filenames include `DEMO`. Demo pauses real-camera connection requests.

The app never enables Wi-Fi, forgets a saved network, disables Android scanning
limits, or forces a global internet route through the camera. Android may retain
the primary network concurrently where supported; otherwise it switches back
when the local camera request is released.

## Features and status

- Live viewing, local JPEG photo capture, manual rotation and mirroring.
- No accounts, ads, analytics SDKs, or cloud services.
- Network and Wi-Fi permissions plus foreground precise/coarse location for
  Android Wi-Fi scanning. No camera, microphone, background location or broad
  photo-library permission.
- The original viewer supports live 640 × 480 video and local photo capture.
- Protocol and UDP tests cover real JPEG reassembly, lost fragments, malformed
  input, size limits, recovery and shutdown.

This version does not include video recording, battery information,
automatic gyro stabilization or firmware updates. It displays camera images;
it provides no medical interpretation. Other camera models are untested.
The app currently targets Android API 30 and is intended for direct APK
installation, rather than submission to Google Play.

## Build on Linux (including WSL)

Use Bash, **JDK 17**, and the **Linux** version of the
[Android SDK Command-Line Tools](https://developer.android.com/tools).
Set `JAVA_HOME` to your Linux JDK folder and `ANDROID_HOME` to your Linux SDK
folder. In WSL, use Linux Java and SDK executables, rather than Windows `.exe`
tools. A checkout on the Windows-mounted filesystem also works.

Install the SDK packages and build:

```bash
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
  "platforms;android-30" "build-tools;30.0.3" "platform-tools"
bash ./build.sh
```

The script compiles the same app source, runs the protocol and automatic
connection policy tests, packages the APK, signs it with your local development
key, and verifies the signature. Output: `build/otoscope-viewer.apk`.

Optional overrides are `BUILD_TOOLS_VERSION` (default `30.0.3`), `COMPILE_SDK`
(default `30`), or `BUILD_TOOLS_DIR` and `ANDROID_JAR` for a custom SDK layout.
If `JAVA_HOME` is unset, the script looks for JDK commands on `PATH`.

Install from Linux using `adb install -r build/otoscope-viewer.apk`. On WSL,
USB access requires separate forwarding/configuration; alternatively copy the
APK to the phone or use Windows `adb` to install it. Building does not require
USB access.

Validated with a full build under Ubuntu in WSL 2 using Linux JDK 17, Android
platform 30 and Build Tools 30.0.3. All 20,123 protocol/UDP checks and 15 automatic
connection checks passed, and the resulting APK's signature was verified.

## Build on Windows

Prerequisites:

- Windows with PowerShell (Windows PowerShell 5.1 or PowerShell 7).
- **JDK 17**, with `JAVA_HOME` set to the JDK installation folder.
- The [Android SDK Command-Line Tools](https://developer.android.com/tools),
  with `ANDROID_HOME` set to the SDK folder.
- SDK packages `platforms;android-30`, `build-tools;30.0.3`, and optionally
  `platform-tools` for USB installation.

Install the packages using the SDK's [sdkmanager](https://developer.android.com/tools/sdkmanager):

```powershell
& "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat" "platforms;android-30" "build-tools;30.0.3" "platform-tools"
```

From the repository folder:

```powershell
.\build.ps1
```

If your PowerShell policy blocks local scripts, you can use a separate process
for this build without changing the saved system policy:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\build.ps1
```

The script compiles the Java source, runs the JVM and localhost UDP tests,
builds and signs the APK, and verifies its signature. The output is
`build/otoscope-viewer.apk`. No Gradle installation or third-party app
dependencies are needed.

You can supply SDK/JDK folders explicitly:

```powershell
.\build.ps1 -AndroidSdk 'C:\Android\Sdk' -JdkPath 'C:\Java\jdk-17'
```

For an SDK stored in a nonstandard layout, use `-BuildToolsDirectory` and
`-AndroidJar` together with `-JdkPath`. These select the Build Tools folder and
platform `android.jar` directly.

### Signing

The build creates `build/local-signing.jks` with a **development-only** password
of `android`. The key and build intermediates are ignored by Git. Keep the
same key locally if you want subsequent builds to update your installation.
The published APK's private signing key is not included. An APK you build with
a different key cannot update the published APK in place; Android requires
uninstalling the existing app first. Use a properly secured signing setup for
any production distribution.

### Project contents

| Path | Purpose |
| --- | --- |
| `src/local/otoscope/viewer/` | Activity, UDP receiver, frame assembler and demo camera |
| `test/` | JVM parser, UDP integration and automatic connection policy tests |
| `AndroidManifest.xml` | Package, supported Android version and permissions |
| `build.sh` / `build.ps1` | Linux / Windows build, tests, signing and signature verification |
| `PROTOCOL.md` | Observed camera protocol and known limits |
| `releases/` | Installable APK and checksum |

## Privacy and independence

The source and distributed APK contain no prefilled camera/network name, phone
identifier, private account details, photos or signing keys. Camera settings are
stored privately on the device and Android backup is disabled. There are no
cloud endpoints or analytics SDKs. No user-specific settings are generated into
the APK during a build.

This is an independent viewer, not the original companion app's code, graphics
or APK. Protocol observations and compatible-device behaviour are documented
without identifying the owner's camera. Original research APKs, phone data,
screenshots and photos are excluded from this repository.
