# RingReminder — keep rules for when R8 (isMinifyEnabled) is turned on.
#
# The app reaches the HyperOS light service through hidden Android interfaces by name and
# reflection (AndroidHiddenApiBypass). Those interfaces live on the boot classpath, so R8
# cannot rename or strip them — the rules below are mostly -dontwarn plus a keep on the one
# bundled library. All reflective access is string-based, so no app symbol is at risk.

# AndroidHiddenApiBypass (bundled dependency — keep it intact).
-keep class org.lsposed.hiddenapibypass.** { *; }

# Hidden/framework classes reached by reflection or Binder transaction, resolved at runtime by
# name (android.app.INotificationManager[$Stub], miui.lights.ILightsManager[$Stub],
# android.os.ServiceManager, android.os.SystemProperties). They are on the boot classpath, so
# R8 only needs to be told not to warn about them.
-dontwarn android.app.INotificationManager
-dontwarn android.app.INotificationManager$Stub
-dontwarn android.os.ServiceManager
-dontwarn miui.lights.**

# App components are kept automatically from the merged manifest (activity, activity-aliases,
# service, receiver) and Compose/AndroidX rules keep the rest, so no explicit app keeps are
# needed here.
