package iad1tya.echo.music.constants

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey

/**
 * Biblioteca ▸ «Fijados» (owner 2026-10-20): the playlists, albums and artists the user pinned to the
 * lower part of the Library. A JSON array of `{kind, id, title, subtitle, cover, …}` in PIN ORDER (the
 * order is the user's own, set in «Editar fijados»). See `utils/LibraryPins.kt`.
 *
 * It lives in the DataStore `settings` and NOT in Room on purpose: a Room table is a schema change, and a
 * migration slip crashes every user on update (registry row 89). The DataStore file survives an app update
 * like every other preference (`SettingsSurviveUpdateTest`). It is NOT in the library backup: the backup
 * ZIP carries only `song.db` (registry «Reglas de contenido de las copias de seguridad»), exactly like the
 * pinned podcasts, the sort order and every other list the user keeps in preferences.
 *
 * These keys sit in their own file (not `PreferenceKeys.kt`) so the Library work does not collide with the
 * other streams that append to that shared file.
 */
val LibraryPinsKey = stringPreferencesKey("libraryPinsV1")

/**
 * Row 955: the pin keys Aura pinned BY ITSELF in Biblioteca ▸ Fijados («Descubrimiento semanal», «Recomendado para ti (IA)»).
 * Row ROWNE4 (owner 2026-12-06: «Fijadas en Inicio, nada en Biblioteca»): nothing writes it any more; a key still in it is a
 * pin Aura made, taken back once by `LibraryPinsStore.dropAutoPinned` (which also takes the key out).
 */
val LibraryAutoPinnedKey = stringSetPreferencesKey("libraryAutoPinnedV1")

/**
 * Row ROWNE4: the playlist ids Aura already pinned BY ITSELF once among the Inicio pins (`speed_dial_item`). A list the user
 * unpins afterwards stays unpinned: it is never pinned automatically again. See `reco/AuraListHomePin.kt`.
 */
val HomeAutoPinnedKey = stringSetPreferencesKey("homeAutoPinnedV1")

/** How the pinned section is ordered: `LibraryPinSort` (MANUAL by default = the user's drag order). */
val LibraryPinSortKey = stringPreferencesKey("libraryPinSort")

/** Direction of the non-manual orders of the pinned section. Ignored by MANUAL. */
val LibraryPinSortDescendingKey = booleanPreferencesKey("libraryPinSortDescending")

/** List or grid of the pinned section (`LibraryViewType`, GRID by default: big covers). */
val LibraryPinsViewTypeKey = stringPreferencesKey("libraryPinsViewType")
