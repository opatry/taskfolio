---
paths:
  - "tasks-app-shared/**/ui/**/*.kt"
---

# Compose UI conventions

- Rows are `AppListItem`, never Material's `ListItem`.
- A container of `AppListItem` is inset with `RowsInset` on both sides, in every pane, sheet or dialog: the rounded shape
  of a row shows once hovered or selected. Content which isn't a row adds the same inset, to stay aligned with the rows.
- A new screen or pane comes with a test of that inset, see `DevelopmentPanesTest`.
- Before reporting UI work as done, render it and compare its spacing with an existing screen.
