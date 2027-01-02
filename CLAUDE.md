# Taskfolio

Task management app built on the Google Tasks API, with OAuth 2.0. Local-first: data lives in Room and syncs with Google Tasks. Kotlin Multiplatform: Android and Desktop (JVM) are the main targets; iOS is a draft in progress on the `ios-target` branch. Known sync bugs are tracked in `sync_checklist.md`.

This repository is self-contained: it never assumes any other checkout exists on the machine.

## Modules (`settings.gradle.kts`)

- `:google:oauth`, `:google:oauth-http`, `:google:tasks`: Google OAuth2 and Google Tasks REST bindings (Ktor client). KMP.
- `:lucide-icons`: Lucide icons for Compose. KMP.
- `:tasks-core`: business logic, Room local-first storage, sync with Google Tasks. KMP.
- `:tasks-app-shared`: all screens and UI components (Compose). KMP.
- `:tasks-app-android`, `:tasks-app-desktop`, `:tasks-app-ios`: thin platform layers over `:tasks-app-shared`. `tasks-app-ios` is an Xcode project in Swift.
- `website/`: Jekyll static site on GitHub Pages.
- `tools/store/`: generates the Google Play screenshots and feature graphic (see its `README.md`).
- `tools/icons/`: generates the app icon for every platform (see its `README.md`).
- `tools/lucide/`: adds icons to `:lucide-icons` and sets their stroke width (see its `README.md`).

## Commands

```sh
./gradlew test testAndroidHostTest jvmTest        # JVM, Android host and Compose UI tests (what CI runs)
./gradlew :tasks-app-desktop:run                  # desktop app
./gradlew :tasks-app-desktop:hotRun               # desktop with Compose hot reload
./gradlew :tasks-app-android:assembleDebug        # debug APK
```

Debug builds need no setup: the debug config and OAuth client JSON are committed. Only the production `google-services.json` is missing from a checkout; use `./_ci/stub_secrets.sh` for it, or decrypt it with `./_ci/decrypt_secrets.sh`. It is never committed.

## Tech stack

- Kotlin, coroutines, Compose Multiplatform with Material 3.
- Ktor client with kotlinx.serialization.
- Room for local persistence (exported schemas are committed in `tasks-app-shared/schemas`).
- Koin for dependency injection.
- Coil for images.
- Coverage via Kover; CI runs build, tests, coverage threshold, licence check and E2E tests from `.github/workflows/`.

## Architecture

- Local-first: screens read local data; the network writes through the local store, and sync reconciles both ways.
- Keep the Google Tasks wire DTOs in `google:tasks`; map them to domain types before they reach `tasks-core` consumers or the UI.
- Shared UI goes in `:tasks-app-shared`. Platform modules hold only what cannot be shared (entry points, platform services, OAuth browser handling).

## Testing

- Behaviour-first tests through the seams the app uses (ViewModel, repository, sync engine), asserting outcomes the product depends on.
- Every bug fix starts with a test that fails without the fix.
- Test names: backtick sentences, Given/When/Then where it helps. Exception: `tasks-app-shared/src/commonTest` also runs on Android devices, where names cannot contain spaces (`minSdk` below 30), so write the sentence with underscores there.
- Coverage is reported by CI; keep it from dropping.

## Attribution (strict)

- No Claude, Anthropic or Claude Code attribution anywhere on GitHub or in git: no `Co-Authored-By` or generated-by trailers in commit messages, no footer in pull request bodies, no mention in issues.
- Do not open, comment on, or flag GitHub issues or pull requests on the user's behalf unless they explicitly ask for that exact action.
- `.claude/settings.json` sets empty commit and PR attribution; keep it that way.

## Working with the agent (worktree flow)

Work starts in a git worktree under `.claude/worktrees/` on its own branch, not in the main checkout.

1. Create the worktree on a task branch from `main` and work only there. Name git targets explicitly (`git -C <worktree> ...`).
2. Commit on the task branch and verify before finishing. Report the branch and stop.
3. Merging into local `main` happens only when the user explicitly asks. Then rebase the task branch onto `main`, re-verify, and merge with `git merge --no-ff <task>` from the main checkout.
4. Clean up after a requested merge: `git worktree remove <path>`, then `git branch -d <task>`, then `rmdir` any empty leftover directory under `.claude/worktrees/` (never `rm -r`).
5. Never push without an explicit request. Never use bare `git stash` or `git stash pop`; stashes are shared across worktrees.
6. Only rebase, rename, reset or delete branches and worktrees this session created. For anything else, list the candidates and ask.

## Rules and conventions

- Kotlin conventions are in `.claude/rules/kotlin.md`, loaded for `*.kt` files.
- Compose UI conventions are in `.claude/rules/compose.md`, loaded for UI files.
- `CONTRIBUTING.md`: commit message pattern, PR with explanation, regression test for each bug fix.
- Copyright years in `LICENSE` and `README.md` are kept in step with the current year.
