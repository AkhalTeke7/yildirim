package com.pricealert.dossier.data.local

import java.util.Locale

/** Stable filter catalogue, independent of the selected week or impact filter.
 * The feed is fetched without a country restriction for this complete catalogue;
 * countries without scheduled events simply have an empty calendar.
 */
internal object CalendarCountries {
    val codes: List<String> = (Locale.getISOCountries().toList() + "ERL").distinct().sorted()
    val query: String = codes.joinToString(",")
}
