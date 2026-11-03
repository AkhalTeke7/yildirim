# Drawing management: Phase 2 progress

This increment adds duplication and position locking to the existing selection toolbar on the web and native chart. Existing appearance and note controls remain available. Grouping and multi-select were added later; see `drawing-phase3.md`.

- Duplicate makes a fresh ID and preserves the original's geometry, note and style. The duplicate starts unlocked, directly on top of the original, and is selected when available so it can be moved. It is a normal undoable addition.
- Lock protects a drawing's position and size, and prevents deleting it with the selection toolbar, eraser or Clear unlocked action. Its style and note can still be edited; the lock is explicitly a *position* lock. Unlocking makes it editable and deletable again. Undo/redo can reverse these actions.
- `locked` is stored as a Boolean; missing values from old data mean false. The web/native API carries it for the shared tools (including long and short positions). Browser-only tools remain browser-local, as before.
- Older versions of the app do not understand this field; a whole-list write from an older client can remove it. The existing concurrent PUT overwrite hazard documented in `drawing-phase1.md` remains unresolved. Use one current-version editor at a time.

The JVM gesture extraction tests the locked move guard; jsdom tests exercise locking, duplication, delete protection, clear and undo; mocked desktop/mobile Chromium tests cover the controls and request payloads. Actual Android build/device and live HTTP/DataStore persistence still require verification. These tests do not establish completion of Phase 1 or of an unspecified full Phase 2 scope.
