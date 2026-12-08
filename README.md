# Port Bay – Build 0.3 (driving slice)

## Build the APK in the cloud (no Android Studio)
1. Create a free GitHub account, make a **new repository**.
2. Upload everything in this folder (keep the `.github` folder – drag-and-drop works on github.com: "Add file → Upload files").
3. Open the **Actions** tab → "Build APK" → it runs automatically (or "Run workflow").
4. When it turns green (~4-8 min) open the run → **Artifacts → PortBay-debug-apk** → download, unzip, send the .apk to the phone and install (allow "install unknown apps").

If the run goes red, open the failed step, copy the last ~30 lines of the log and send them back.

## What is real in this build
- Real BMW M3 E46 GTR model (converted from your USDZ with tools/convert_usdz.py, textures kept at 512px, normal/metal maps not used yet).
- Arcade driving physics, drift, kerb/rail collision, chase camera, multi-touch controls.
- A closed ~2.8 km loop with 4 regions (downtown, highway, mountains, winter) – procedural, NOT the supplied Postwar City / Mountain Peak USDZ yet.

## Not in this build (do not expect)
Police, heat, races, Blacklist, weather, Skyline/Ferrari, tunnels/bridges, spinning wheels, the 7 km map, menus/audio.

The four original USDZ files are not in this zip (they are 50 MB); keep them in `source_assets/`.
