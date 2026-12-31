# Lucide icons tooling

Adds [Lucide icons](https://lucide.dev/icons/) to `:lucide-icons`, and keeps their stroke width consistent.

```sh
node tools/lucide/icons.mjs add star party-popper    # adds icons, or updates them, from the latest Lucide
node tools/lucide/icons.mjs stroke                   # applies the stroke widths to every icon
node tools/lucide/icons.mjs dots                     # lists the icons with dots
```

The icons are thinner than Lucide's own, with a stroke width of 2. A dot is as large as its stroke, so it would be barely
visible: dots get a wider one. Both widths are at the top of `icons.mjs`: change them there, then run `stroke`.

Dots are found from their shape: a line too short to be seen, of which only the round caps show, or a circle of radius 1
at most.

The home screen widget and the launcher shortcut can't use `:lucide-icons`: their icons are Android drawables,
`ic_widget_*.xml` and `ic_shortcut_*_foreground.xml` in `tasks-app-android`, which this script doesn't update. Keep the
same widths there.

Requirements: Node, and a network access to add icons.
