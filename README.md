# DarkAngel Toolbox (Android app)

The toolbox runs inside a small app so it can replace the game's files through **Shizuku**.

## Build the APK (no Android Studio needed)
1. Make a free account on github.com and create a new **empty repository**.
2. Upload ALL files and folders from this project (keep the folder structure, including the hidden `.github` folder).
3. Open the **Actions** tab, pick **Build APK**, press **Run workflow**. Wait about 5 minutes.
4. Open the finished run, scroll to **Artifacts**, download **DarkAngelToolbox-apk**, unzip it and install `app-debug.apk`.

(Android Studio also works: open this folder, then Build > Build APK.)

## Use it
1. Install and start the **Shizuku** app (Wireless debugging method). Restart it after every phone reboot.
2. Open DarkAngel Toolbox, open Item Workshop / Trophy Maker / Pet Summoner / Hat Pirator.
3. Pick **Game Inventory** (or **Game Companion**). The first time, allow DarkAngel Toolbox inside the Shizuku popup.
4. Choose your slot in the file manager, edit, then save. The game's file is replaced.

## Safety
- Before every replace the old file is copied to `Download/DarkAngel/backups`.
- The app can only write `the_inventory` and `active_companions` inside Slot0 to Slot2 of `com.abstractsoft.hybridanimals`.
- After writing, the file size is checked. If it does not match, you get a red error.
- Other downloads (backups, Web/Custom option) are saved to `Download/DarkAngel`.

## Update the toolbox page
Replace `app/src/main/assets/index.html` with a newer DarkAngel_Toolbox.html and build again.
