# FoxFW Companion (Android) — Install From Scratch

A start-to-finish guide to clone and compile the **FoxFW-ANDROID** app on a
**fresh Windows 11** machine. Follow the steps in order; each section ends with
a quick verification so you catch a problem before it compounds.

> **You do NOT need Qt.** Qt is for the desktop FoxDen / qFlipper app, not this
> Android app. Skip any Qt install for the companion — nothing in the Android
> build references it.

**What the build actually uses (all pinned by the project):**

| Component | Version the project pins | How it's obtained |
|---|---|---|
| Android Studio | **Quail (2026.1.4) or newer stable** (must support AGP 9.4.x) | you install |
| Android Gradle Plugin (AGP) | 9.4.1 | auto (Gradle) |
| Gradle | 9.9.3 | auto (wrapper — no manual install) |
| Kotlin | 2.4.21 | auto (Gradle) |
| Compose BOM | 2026.09.00 | auto (Gradle) |
| Chaquopy (Python-on-Android) | 17.1.0 | auto (Gradle) |
| JDK | **21** (LTS) | you install |
| Android SDK Platform | **API 37** (compileSdk/targetSdk; minSdk 26) | SDK Manager |
| Android NDK | **26.1.10909125** (exact) | SDK Manager |
| CMake | **3.22.1** (exact) | SDK Manager |
| Python (host) | **optional** — 3.10–3.14 if installed | you install (optional) |

---

## 0. Download everything up front

Grab these first so you're not interrupted mid-setup. Links are the official
vendor pages (they always serve the current build); the versions in brackets
are what was current at the time of writing (Dec 2026).

1. **Android Studio** (latest stable) — https://developer.android.com/studio
   - Current stable is **Quail (2026.1.4)**. Any stable from Quail onward works
     (it must support AGP 9.4.x). Do **not** grab a Canary/Preview build.
2. **Eclipse Temurin JDK 21 (Windows x64 .msi)** —
   https://adoptium.net/temurin/releases/?version=21&os=windows&arch=x64&package=jdk
   - Current: **21.0.9+10**. Direct MSI:
     `https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.9%2B10/OpenJDK21U-jdk_x64_windows_hotspot_21.0.9_10.msi`
   - Any **21.0.x** is fine — the build just needs JDK **21**.
3. **Git for Windows** (gives you **Git Bash**) — https://git-scm.com/download/win
4. **GitHub Desktop** — https://desktop.github.com/download/
5. **(Optional) Python 3.13 (Windows installer, 64-bit)** —
   https://www.python.org/downloads/windows/
   - Pick a **3.13.x** build (e.g. 3.13.16). Optional — see §5. Chaquopy 17
     supports Python 3.10–3.14; 3.13 is the safe choice.
6. **Your release keystore** — `foxfw-release.jks` **and its passwords.** These
   are **not downloadable** — they come from your own backup. You only need them
   for an *official signed* build (see §8). Without them the app still builds and
   installs, signed with the debug key.

---

## 1. Git for Windows (Git Bash)

1. Run the Git for Windows installer. Defaults are fine. The one choice worth
   confirming: on "Adjusting your PATH environment" leave the recommended
   **"Git from the command line and also from 3rd-party software."**
2. This installs **Git Bash** (Start → "Git Bash").

**✓ Verify** — open **Start → Run → `cmd`** (or Git Bash) and run:
```
git --version
```
Expect something like `git version 2.4x.x.windows.1`.

---

## 2. GitHub Desktop

1. Run the GitHub Desktop installer and launch it.
2. **File → Options → Accounts → Sign in** to your GitHub account (the one with
   access to the FoxFW-ANDROID repository).

**✓ Verify** — GitHub Desktop shows your signed-in avatar top-right.

---

## 3. JDK 21

1. Run the Temurin 21 `.msi`. On the feature screen, enable **"Set JAVA_HOME
   variable"** and **"Add to PATH"** (both are off by default).
2. Default install path is `C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot\`.
   - `compile_apk.bat` auto-finds a JDK 21 under `D:\.jdks\*21*` **or**
     `C:\Program Files\Eclipse Adoptium\jdk-21*`, so the Program Files location
     works out of the box. (If you keep JDKs under `D:\.jdks\`, drop it there
     instead — the batch checks that first.)

**✓ Verify** — new `cmd` window:
```
java -version
javac -version
```
Both should report **21.0.x**. If `java -version` shows a different major
version, fix `JAVA_HOME` / PATH before continuing.

---

## 4. Android Studio + SDK components

1. Run the Android Studio installer (Quail or newer). Accept the standard
   components. Launch it and let the **Setup Wizard** finish its first-run SDK
   download.
2. Open **SDK Manager** (Android Studio welcome screen → **More Actions → SDK
   Manager**, or **Settings → Languages & Frameworks → Android SDK**).
3. **SDK Platforms** tab → tick **Android API 37**.
4. **SDK Tools** tab → tick **"Show Package Details"** (bottom-right), then
   select these **exact** versions:
   - **NDK (Side by side) → `26.1.10909125`**
   - **CMake → `3.22.1`**
   - **Android SDK Build-Tools** (latest)
   - **Android SDK Platform-Tools** (latest — gives you `adb`)
   - **Android SDK Command-line Tools (latest)**
5. Click **Apply** and let it download.

> The exact **NDK 26.1.10909125** and **CMake 3.22.1** matter — the native
> Sub-GHz decoder (`libfoxdecode.so`) is built with them. A different NDK/CMake
> will fail the native build or warn about a version mismatch.

**✓ Verify** — the SDK is usually at
`C:\Users\<you>\AppData\Local\Android\Sdk`. In `cmd`:
```
"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb" --version
```
Expect `Android Debug Bridge version 1.0.xx`.

---

## 5. (Optional) Python 3.13

The decode/forge engine is pure Python, bundled into the app by **Chaquopy** at
build time. **You do not need a host Python to build** — if none is on PATH,
Chaquopy still bundles the raw `.py` sources and only skips the `.pyc`
precompile step. Install Python only if you want that precompile (slightly
faster first-run on device) or plan to run the Python engine on your PC.

1. Run the Python 3.13 installer. **Tick "Add python.exe to PATH"** on the first
   screen, then **Install Now.**

**✓ Verify** — new `cmd`:
```
python --version
```
(or `py --version`). Expect `Python 3.13.x`.

> If you install it, keep it within Chaquopy's supported range (3.10–3.14). If
> the build later needs to be pointed at a specific interpreter, set
> `foxfw.buildPython=<full path to python.exe>` in a local (git-ignored)
> `gradle.properties`.

---

## 6. Clone the repository — in BOTH GitHub Desktop and Git Bash

The project is developed with GitHub Desktop for day-to-day commits, and Git
Bash is handy for scripted/manual git. Set up both so either is ready.

**GitHub Desktop:**
1. **File → Clone repository → GitHub.com** tab (or **URL** tab).
2. Pick/enter **FoxFW/FoxFW-ANDROID** (the repo you have access to).
3. **Local path:** `D:\FoxFW-ANDROID`  *(keep it on `D:\` — the project's build
   scripts, e.g. `compile_apk.bat`, hard-code `D:\FoxFW-ANDROID`).*
4. **Clone.**

**Git Bash** (to confirm the same checkout works from the shell):
```bash
cd /d/
git clone https://github.com/FoxFW/FoxFW-ANDROID.git   # only if not already cloned by Desktop
cd /d/FoxFW-ANDROID
git status
```
If GitHub Desktop already cloned it to `D:\FoxFW-ANDROID`, just `cd /d/FoxFW-ANDROID`
in Git Bash and run `git status` — you share the same working copy.

**✓ Verify** — in `D:\FoxFW-ANDROID` you see `app\`, `gradlew.bat`,
`settings.gradle.kts`, `compile_apk.bat`, `README.md`.

---

## 7. First build (debug)

**Option A — Android Studio (recommended for the first build):**
1. **Open** → select `D:\FoxFW-ANDROID`.
2. Let **Gradle sync** run. First sync downloads Gradle 9.9.3, AGP, Kotlin,
   Chaquopy and the dependencies — give it time. If prompted to use the
   project's JDK, point it at your **JDK 21** (or Android Studio's bundled
   JDK 21 "JBR" — either works).
3. **Build → Make Project** (or **Build → Build Bundle(s) / APK(s) → Build
   APK(s)**).

**Option B — command line (`compile_apk.bat`):**
1. Double-click `D:\FoxFW-ANDROID\compile_apk.bat`.
2. Choose **[1] Build Debug APK**.
3. It pins JDK 21, cleans the native `.cxx`, runs `:app:assembleDebug`, and
   writes a full log to `logs\build_<timestamp>.log`.

**✓ Verify** — the debug APK lands at
`app\build\outputs\apk\debug\app-debug.apk`. Install it:
```
"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb" install -r app\build\outputs\apk\debug\app-debug.apk
```
(with the phone in USB debugging mode), or copy the APK to the phone and open it.

---

## 8. Re-add release signing (your keystore + password)

Needed **only** for an *official signed* release. Debug builds and even release
builds work without it (they fall back to the debug key). The real signing key
and its passwords are **git-ignored** and never in the repo, so a fresh clone
has neither — you add them back by hand:

1. Copy your **`foxfw-release.jks`** (from your backup) into the repo — e.g.
   `D:\FoxFW-ANDROID\foxfw-release.jks`. *(It's git-ignored, so it stays out of
   commits.)*
2. In the repo root, copy **`keystore.properties.sample` → `keystore.properties`**.
3. Open `keystore.properties` and fill in your own values:
   ```
   storeFile=foxfw-release.jks          # path, absolute or relative to the repo root
   storePassword=<your store password>  # the password you already know
   keyAlias=<your key alias>
   keyPassword=<your key password>
   ```
   *(This guide deliberately does not contain the actual password — type the one
   you hold. `keystore.properties` is git-ignored and must never be committed.)*

**✓ Verify** — `keystore.properties` exists in the repo root and points at a
real `.jks`. Running `git status` should **not** list either file (both are
ignored). If git shows them, stop and check `.gitignore` before any commit.

---

## 9. Build + install the signed release

- **Android Studio:** **Build → Generate Signed Bundle / APK**, or just
  **Build APK(s)** on the `release` variant (it now uses your `foxfw` key
  because `keystore.properties` is present).
- **compile_apk.bat:** choose **[2] Build Signed APK**. It runs an
  `ensure_keystore` check, then `:app:assembleRelease`.

**✓ Verify** — the signed APK lands at
`app\build\outputs\apk\release\app-release.apk`. Install it over any previous
build with the **same** signing key (a different key won't install over an
existing copy — uninstall first if you switch keys).

---

## Verification checkpoints (quick reference)

Run each in **Start → Run → `cmd`** (new window after installs so PATH is fresh):

| Check | Command | Expect |
|---|---|---|
| Git | `git --version` | `git version 2.4x.x` |
| JDK | `java -version` | `21.0.x` |
| Java compiler | `javac -version` | `javac 21.0.x` |
| adb (platform-tools) | `"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb" --version` | `1.0.xx` |
| Python (optional) | `python --version` | `3.13.x` |
| Gradle wrapper | `cd /d D:\FoxFW-ANDROID && gradlew.bat --version` | `Gradle 9.9.3` |

---

## Troubleshooting

- **Gradle sync fails on AGP version** → your Android Studio is older than Quail.
  Update to the latest stable (it must support **AGP 9.4.x**).
- **"NDK not configured" / native build fails** → the exact **NDK 26.1.10909125**
  and **CMake 3.22.1** aren't installed. Re-open SDK Manager → SDK Tools → "Show
  Package Details" and install those exact versions.
- **`java -version` shows the wrong version** → set `JAVA_HOME` to your JDK 21
  folder and put `%JAVA_HOME%\bin` first on PATH, or just let `compile_apk.bat`
  pick the JDK 21 it locates.
- **Release APK won't install over the old one** → it was signed with a different
  key. Uninstall the existing app first, or reuse the same keystore.
- **Build is slow the first time** → expected. Gradle is downloading the whole
  toolchain. Subsequent builds are far faster.
- **Keystore files show in `git status`** → do **not** commit. Confirm
  `*.jks` and `keystore.properties` are in `.gitignore`.
