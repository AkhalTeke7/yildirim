#!/usr/bin/env python3
"""Source guards only; Android decoders/rendering must still be tested on a device."""
from pathlib import Path
root = Path(__file__).resolve().parents[2] / 'app/src/main'
java = root / 'java/com/pricealert/dossier'
quality = (java / 'data/journal/JournalImageQuality.kt').read_text(encoding="utf-8")
repo = (java / 'data/journal/JournalRepository.kt').read_text(encoding="utf-8")
screen = (java / 'ui/journal/JournalScreen.kt').read_text(encoding="utf-8")
routes = (java / 'remote/FeatureRoutes.kt').read_text(encoding="utf-8")
assert 'JOURNAL_PREVIEW_DIMENSION = 1280' in quality
assert 'JOURNAL_DETAIL_DIMENSION = 4096' in quality
assert 'Bitmap.Config.ARGB_8888' in quality
assert 'journalImageSampleSize(width, height, maxDimension)' in quality
assert 'journalImageDecodeOptions(bounds.outWidth, bounds.outHeight, JOURNAL_DETAIL_DIMENSION)' in repo
assert 'decodeJournalImage(dataUrl, maxDimension = JOURNAL_DETAIL_DIMENSION)' in repo
writer = repo.split('private fun writeCompressedBitmap(', 1)[1].split('\n    /**', 1)[0]
assert 'Bitmap.CompressFormat.PNG' in writer and '.png"' in writer
assert 'JPEG' not in writer.replace('// avoid a second resize/JPEG pass', '')
assert 'createScaledBitmap' not in writer
assert 'source.recycle()' in writer and 'target.delete()' in writer
assert 'if (highResolution) return decodeJournalImage' in screen
assert screen.index('if (highResolution) return decodeJournalImage') < screen.index('journalImageMemoryCache.get(src)')
zoom = screen.split('private fun ZoomableImage(', 1)[1]
assert 'highResolution = true' in zoom
assert 'filterQuality = FilterQuality.High' in screen
assert 'file.extension.equals("png", true)' in repo
assert 'return "data:$mime;base64,$encoded"' in repo
assert 'ContentType.Image.PNG else ContentType.Image.JPEG' in routes
assert 'Bitmap.CompressFormat.JPEG, 62' not in repo
print('OK — bounded detail decode, separate preview path, lossless storage and PNG/JPEG backup/HTTP source guards')
