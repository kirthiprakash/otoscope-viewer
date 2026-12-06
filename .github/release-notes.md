An alternative to the vendor-provided APK for compatible Wi-Fi otoscope cameras,
with source you can inspect and build yourself.

## Download

Under **Assets**, download the `.apk` file to your Android phone and open it to
install. Android 10 or newer is required. `SHA256SUMS.txt` contains its checksum.
No build tools are needed to install this prebuilt APK.

## Included

- Live video, local photo capture, rotation and mirroring.
- Optional automatic connection while the viewer is open.
- Private on-device camera settings; no prefilled camera Wi-Fi name.
- Offline demo mode.

Android requires location permission and the phone's Location switch for Wi-Fi
scanning. The app uses this to find the camera; it does not request GPS coordinates
or upload scan results. Android asks for camera-network connection approval on
first use. Video recording is not included.

This is the existing tested, locally signed APK. The publishing workflow verifies
its checksum and uploads it without rebuilding it or accessing its signing key.
