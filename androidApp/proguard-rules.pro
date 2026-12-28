# The libraries ship their own consumer rules. Every rule added here is listed in the PR that adds it, with
# the R8 message or the crash that asked for it.

# R8 removes what isn't used and shortens names, but doesn't optimize. With that on, R8 9.5.29 made two
# different classes.dex from the same input, so F-Droid's build wouldn't always match.
-dontoptimize

# kotlinx-datetime uses it only in JvmTimeZone.toString(), which the app never calls. android.jar doesn't have it.
-dontwarn java.time.zone.ZoneRulesProvider
