---
paths:
  - "**/*.kt"
---

# Kotlin conventions

- Prefer immutability when possible.
- Use `data class` for models.
- Prefer `sealed interface` over `sealed class` when possible and relevant.
- Nest `sealed interface` implementations within the interface.
- Within `sealed interface`, use `data object` instead of simple `object`.

```kotlin
sealed interface Xxx {
    data object Something : Xxx
    data class Blah(val x: String) : Xxx
}
```

For enums or `sealed interface`/`class`, when using `when`, prefer exhaustive matching instead of `else` fallback.
This helps with refactoring and code evolution.

When updating `Flow`, use `flow.update { it.copy(...) }` when possible and relevant.

When a function has several parameters, prefer multi-line formatting when the line becomes too long.
Use a trailing comma for the last parameter to ease future code evolution and parameter reordering.
