# Glance creates each ActionCallback by reflection, through its no-arg constructor.
# R8 removes it as nothing calls it, and the widget buttons would do nothing in release builds.
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback {
    <init>();
}
