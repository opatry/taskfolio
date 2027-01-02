---
layout: home
title: Taskfolio
---

**Taskfolio** is a personal project designed to showcase my Android development skills.
The app is a lightweight task manager that integrates with [Google Tasks](https://developers.google.com/tasks) through its REST API,
adhering to a clean and modern MVVM architecture. I’ve used [Kotlin Multiplatform](https://kotlinlang.org/docs/multiplatform.html),
[Jetpack Compose](https://developer.android.com/compose) and
[Material Design 3](https://developer.android.com/develop/ui/compose/designsystems/material3) to create a smooth and visually appealing UI,
while also incorporating Room for local data persistence and OAuth 2.0 for secure authentication.

This project highlights the breadth of my Android knowledge, from API integration and UI design to database management and CI/CD setup.
It’s designed not just as a functioning task manager, but as a demonstration of my ability to deliver well-structured, maintainable,
and scalable Android apps.

[![Taskfolio Android Application](assets/GetItOnGooglePlay_Badge_Web_color_English.png)](https://play.google.com/store/apps/details?id=net.opatry.tasks.app)

| --- | --- | --- | --- | --- | --- |
| ![Task lists](screenshots/1_lists.png) | ![Tasks by due date](screenshots/2_work.png) | ![Subtasks](screenshots/3_subtasks.png) | ![Task editor](screenshots/4_edit.png) | ![All tasks complete](screenshots/5_done.png) | ![Dark mode](screenshots/6_dark.png) |

## 🎯 Project intentions

- [x] Showcase my expertise in Android application development
- [x] Demonstrate UI development using Jetpack Compose with Material Design 3.
- [x] Include local-first capabilities for local data storage using Room.
- [x] OAuth 2.0 authentication.
- [x] Provide sync capabilities with Google Tasks for seamless task management.
- [x] Illustrate my ability to set up CI/CD pipelines and publish apps to the Play Store.

## ❌ Out of scope

This project is not intended as a comprehensive task manager for public use.
I do not aim to implement advanced features beyond what is supported by the Google Tasks REST API.

Some features exist in the official Google Tasks apps but are not exposed by the REST API. They most likely rely on internal APIs, so they are out of reach for this project.

- no task list reordering
- no starred task
- no task priority
- dates only, no time of day
- no task recurrence
- limited hierarchy (2 levels)

## 🛠️ Tech stack

- [Kotlin](https://kotlinlang.org/), [Multiplatform (aka KMP)](https://kotlinlang.org/docs/multiplatform.html) (currently Desktop & Android are supported)
  - iOS wasn’t initially planned, but I bootstrapped a [PR to evaluate the feasibility of the iOS target](https://github.com/opatry/taskfolio/pull/269). It turned out to be quite achievable and just needs some polishing.
  - Web is not planned any time soon (contribution are welcome 🤝)
- [Kotlin coroutines](https://kotlinlang.org/docs/reference/coroutines/coroutines-guide.html)
- [Ktor client](https://ktor.io/) (+ [Kotlinx serialization](https://kotlinlang.org/docs/serialization.html))
- [Ktor server](https://ktor.io/) for the [Google OAuth2](https://developers.google.com/identity/protocols/oauth2) sign-in redirect on desktop
- [Room](https://developer.android.com/training/data-storage/room) for local persistence
- [Koin](https://insert-koin.io/) for dependency injection
- [Material Design 3 Components](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [Jetpack Compose](https://developer.android.com/jetpack/compose), [Multiplatform (aka CMP)](https://www.jetbrains.com/compose-multiplatform/)
- Kinda follows [Google architecture guidelines](https://developer.android.com/topic/architecture)
- [Coil](https://coil-kt.github.io/coil/)
- [Lucide Icons](https://lucide.dev/icons/) for Compose
- [GitHub Actions](https://docs.github.com/en/actions) for CI
  - build Android & Desktop apps
  - run tests
  - compute code coverage & check threshold
  - publish app on Play Store
  - publish companion website on [Github pages](https://pages.github.com/)

## 🔗 Links

- <span class="svg-icon">{% include lucide-icon-github-1px.svg %}</span> [opatry/taskfolio](https://github.com/opatry/taskfolio)
- <span class="svg-icon">{% include lucide-icon-twitter-1px.svg %}</span> [o_patry](https://twitter.com/opatry)
- <span class="svg-icon">{% include lucide-icon-shield-check-1px.svg %}</span> [Privacy Policy]({% link legal/privacy-policy.md %})
