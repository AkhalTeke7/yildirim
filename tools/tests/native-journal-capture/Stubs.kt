// Minimal stand-ins for Android, Room and the Compose types JournalCaptureService
// touches, so the production file itself is compiled by kotlinc rather than read.
package android.content

class Context {
    val filesDir: java.io.File = java.io.File(System.getProperty("java.io.tmpdir"), "capture-test")
}
