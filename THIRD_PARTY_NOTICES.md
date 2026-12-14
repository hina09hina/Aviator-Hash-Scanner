# Third-party components and notices

This repository includes or references third-party software. The MIT license in the repository root applies to the original project code only; it does not replace the licenses of third-party components.

The Android app declares these external dependencies in `app/build.gradle.kts`:

- AndroidX AppCompat (`androidx.appcompat:appcompat`)
- AndroidX Core (`androidx.core:core`)
- AndroidX WorkManager (`androidx.work:work-runtime`)
- Google ML Kit Text Recognition (`com.google.mlkit:text-recognition`)
- Google Material Components (`com.google.android.material:material`)
- AndroidX ExifInterface (`androidx.exifinterface:exifinterface`)
- AndroidX Activity (`androidx.activity:activity`)
- JUnit (`junit:junit`, test scope)

These components are distributed under their respective upstream licenses and terms. The Gradle wrapper scripts and wrapper JAR are distributed under the Gradle wrapper's Apache License 2.0 notice. Review the license files and notices supplied by each upstream project before redistributing binaries or creating a bundled notices screen/file.

This list is a dependency inventory, not a generated or exhaustive binary license report. Before publishing a release, generate and review a complete dependency license report for the exact release variant, including transitive dependencies. Do not claim that the MIT license covers those dependencies.
