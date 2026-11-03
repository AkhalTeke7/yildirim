package com.pricealert.dossier.pine
object PineEngine { fun detectVersion(code: String) = if (code.contains("//@version=6")) 6 else 5 }
