package com.olibrauma.dipteracore.engine.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A choice saved by id. **The id is used for saving, so it must never change once set.** */
interface Identified {
    val id: String
}

/** The entry of [E] whose id is [id]. Null if missing or unknown. */
inline fun <reified E> byId(id: String?): E? where E : Enum<E>, E : Identified =
    enumValues<E>().firstOrNull { it.id == id }

/**
 * One device-local setting. **Holds the flow of the current value together with its storage.**
 *
 * Storage for settings that have nothing to do with the vSIM or Soracom (model, interval, format and so on).
 * Reads and writes both go through [normalize], so out-of-range values are never held.
 */
class Preference<T>(
    context: Context,
    file: String,
    private val load: SharedPreferences.() -> T,
    private val store: SharedPreferences.Editor.(T) -> Unit,
    private val normalize: (T) -> T = { it },
) {
    private val prefs = context.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    private val _value = MutableStateFlow(normalize(prefs.load()))
    val value: StateFlow<T> = _value.asStateFlow()

    fun set(next: T) {
        val normalized = normalize(next)
        _value.value = normalized
        prefs.edit { store(normalized) }
    }

    /** Makes the next value from the current one and saves it. */
    fun update(change: (T) -> T) = set(change(_value.value))
}

/** A setting for a choice saved by id. [default] if nothing is saved or an unknown id remains. */
inline fun <reified E> enumPreference(
    context: Context,
    file: String,
    key: String,
    default: E,
): Preference<E> where E : Enum<E>, E : Identified = Preference(
    context,
    file,
    load = { byId<E>(getString(key, null)) ?: default },
    store = { putString(key, it.id) },
)
