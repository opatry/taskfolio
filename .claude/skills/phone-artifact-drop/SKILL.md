---
name: phone-artifact-drop
description: Hand a built Taskfolio APK (or any local file) to the person when they are away from the laptop. Use on "I'm working from my phone", "send me the build so I can test", "give me a link I can open on the device", "can you serve the apk", "I'm not on the same network". Builds the APK at an exact commit, identifies it (package, signer, sha256), serves it over Tailscale with a landing page and install notes, proves the delivered APK contains the change, and tears the route down.
---

# Phone artifact drop

The person is on a phone, not at the machine holding the build. Deliverable: **one URL** they can open on the phone,
serving an APK they can install, plus screenshots of what it shows. Two failures are worse than being slow: an APK that
isn't the commit you think it is, and a link that silently cannot be reached.

Everything lives in one throw-away directory, never in the repository:

- `$DROP/src`: the checkout that is built. It holds secrets: **never serve it**.
- `$DROP/www`: the only directory that is served.

Shell variables may not survive from one command to the next: note the value of `DROP`, `SHA`, `PORT` and `HTTPS_PORT`,
and set them again.

## 1. Build an exact commit

Never serve an APK from the `build/` directory of a working tree: another agent may be editing it. Commit the change on
its task branch first, then build that commit in a detached worktree (temporary, so not under `.claude/worktrees/`):

```bash
MAIN=$(dirname "$(git rev-parse --path-format=absolute --git-common-dir)")   # the main checkout
SHA=$(git rev-parse --short <commit>)
DROP=$(mktemp -d) && mkdir "$DROP/www" && echo "$DROP"
git -C "$MAIN" worktree add --detach "$DROP/src" "$SHA"

# ignored by git: path of the SDK, and the Google client without which nobody can sign in
cp "$MAIN/local.properties" "$DROP/src/"
mkdir -p "$DROP/src/tasks-app-android/src/main/assets"
cp "$MAIN"/tasks-app-android/src/main/assets/client_secret_*.json "$DROP/src/tasks-app-android/src/main/assets/"

(cd "$DROP/src" && ./gradlew :tasks-app-android:assembleDebug -q)
git -C "$DROP/src" status --porcelain | wc -l         # must be 0: a clean checkout
cp "$DROP/src/tasks-app-android/build/outputs/apk/debug/tasks-app-android-debug.apk" "$DROP/www/taskfolio-debug-$SHA.apk"
```

- If the main checkout has no `client_secret_*.json`, ask the person to run `_ci/decrypt_secrets.sh` (it needs their
  passphrase). Without it, say on the page that signing in does not work.
- Keep the sha in the file name, and a single APK in `www`: nobody should be able to grab the wrong build.
- Serve the debug build. It is a separate app, installed next to the published one. A release build made here has the
  package of the published app but another signer: it installs only once the published app is uninstalled, with its
  data. Serve one only if the person asks for it, and tell them that first.

## 2. Identify the APK

```bash
APK="$DROP/www/taskfolio-debug-$SHA.apk"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$BT/aapt2" dump badging "$APK" | grep -E "^package|application-label:|launchable-activity"
"$BT/apksigner" verify --print-certs "$APK" | grep "SHA-256 digest"
keytool -J-Duser.language=en -list -v -keystore "$DROP/src/tasks-app-android/dev.keystore" -storepass devdev 2>/dev/null | grep "SHA256:"
shasum -a 256 "$APK"
```

Expect `net.opatry.tasks.app.dev`, labelled `T4skf0l10 d3v`, and the same fingerprint twice (written differently): the
install then updates the debug build already on the phone and keeps its data. Otherwise, the page has to say so.

## 3. Fill the landing page

Copy `drop-template.html`, next to this file, to `$DROP/www/index.html` and replace every `{{PLACEHOLDER}}`:

| Placeholder | Value |
|---|---|
| `BUILD_TYPE` | `debug` or `release`, in lower case: it picks the colours of the icon |
| `PACKAGE`, `APP_LABEL`, `SHA256` | From section 2 |
| `SHA`, `APK_FILE` | From section 1. `APK_FILE` is the file name alone |
| `SIZE` | Such as `29 MB` |
| `CLEAN_NOTE` | `, clean checkout`, or a warning if `git status` was not empty |
| `SIGNER_NOTE` | Whether it updates the debug build in place, or needs an uninstall first |
| `CHANGES_LI`, `CHECKLIST_LI` | `<li>` items: what changed since the build they have, what to check |
| `SCREENSHOTS_FIGURES` | `<figure><img src="…" alt="…"><figcaption>…</figcaption></figure>` for the images copied to `www` (section 4) |
| `CLOSE_TIME` | When the route will be closed (section 6) |

`grep -o '{{[A-Z_0-9]*}}' "$DROP/www/index.html"` must then print nothing. Keep the download link first.

## 4. Prove that the APK contains the change

Searching the APK for the new code proves little. Run the very file you serve, and exercise the change. Use apksim (see
the `apksim` skill) with that file and an instance of its own:

```bash
ANDROID_CLI_APKSIM=1 android apksim -- "$APK" --headless --instance "drop-$SHA" --timeout 300     # in the background
ANDROID_CLI_APKSIM=1 android apksim -- screenshot "drop-$SHA" "$DROP/www/proof.png"
ANDROID_CLI_APKSIM=1 android apksim -- ctl "drop-$SHA" quit
```

For what apksim cannot show (widget, launcher shortcuts, Google sign-in), use a device or an emulator that is connected:

```bash
adb -s <serial> install -r "$APK"
adb -s <serial> shell am start -n net.opatry.tasks.app.dev/net.opatry.tasks.app.MainActivity
adb -s <serial> exec-out screencap -p > "$DROP/www/proof.png"
```

Look at each screenshot before publishing it: no personal task or account on it. If something could not be exercised, say
so on the page and in chat.

## 5. Serve it over the tailnet

The phone is on another network, and the macOS firewall may block a Python server: let Tailscale be the listener, in
front of a server that only this machine reaches. Other drops may be open, from other sessions or projects: take free
ports and leave theirs alone.

```bash
tailscale status                                      # is THEIR phone online?
tailscale serve status                                # HTTPS ports already taken
lsof -nP -iTCP -sTCP:LISTEN | grep ':81[0-9][0-9]'    # local ports already taken

PORT=<free local port>; HTTPS_PORT=<free HTTPS port, such as 8446>
nohup python3 -m http.server "$PORT" --bind 127.0.0.1 --directory "$DROP/www" >"$DROP/server.log" 2>&1 &
echo $! > "$DROP/server.pid"
tailscale serve --bg --https="$HTTPS_PORT" "http://127.0.0.1:$PORT"
tailscale serve status                                # the URL: https://<machine>.<tailnet>.ts.net:<HTTPS_PORT>
curl -s -m 25 https://<machine>.<tailnet>.ts.net:$HTTPS_PORT/taskfolio-debug-$SHA.apk | shasum -a 256   # same as section 2
```

- Read the names of the machine and tailnet each time, and never commit them.
- `tailscale serve` only, never `tailscale funnel`: funnel opens the route to the whole internet.
- If their phone is `offline`, say so: the link cannot work until they turn Tailscale on.
- A download that works from this machine does not prove that the phone reaches it.

Then give the URL in chat, with the commit, what to check, and when the link closes.

## 6. Close the route, and say so

Close it once they are done, and never leave it open past the session. Touch only what this drop opened: no
`tailscale serve reset`, no `pkill`.

```bash
tailscale serve --https="$HTTPS_PORT" off
kill "$(cat "$DROP/server.pid")"
git -C "$MAIN" worktree remove "$DROP/src"
```

Tell the person that the link is closed, and offer to open it again.
