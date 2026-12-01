# Third-party software

Sleepn't is licensed GPL-3.0-or-later (see `LICENSE`). It bundles only these open-source libraries, all
Apache-2.0 licensed and fetched from Maven Central or Google's Maven:

* AndroidX: Core, Activity, Lifecycle, Navigation, Compose (UI, Material 3, icons), Room, CameraX
* Kotlin standard library, kotlinx.coroutines, kotlinx.serialization
* ZXing core (QR and barcode decoding)

Native libraries (Apache-2.0, from AndroidX, pulled in by CameraX and Compose graphics): `libimage_processing_util_jni.so`, `libsurface_util_jni.so`, `libandroidx.graphics.path.so`. Nothing else native is allowed; `scripts/verify-fdroid.sh` checks this.

There are no bundled fonts, images, sounds or other binary assets other than the app icons, which are drawn in
code by `tools/gen_icons.py`. All game graphics are drawn at runtime with Compose and system emoji.

Not used, on purpose: Google Play services, ML Kit, Firebase, or any other proprietary library.
