Empty stand-ins for the `androidx.test` classes Robolectric starts up with. The real ones are Android
libraries (.aar) that plain Maven cannot put on the classpath, and these tests do not use them.
