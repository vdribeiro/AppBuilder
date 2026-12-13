package com.app.builder.ui.feature.translation

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.Translation
import com.app.builder.domain.Translation.Property
import com.app.builder.test.TestCase

class TranslationFiltersTest: TestCase() {

    /** A translation whose key sorts before, and whose value sorts after, those of [second]. */
    private val first = Translation(
        languageIso = "en",
        key = "alpha_key",
        value = "Zulu text"
    )

    /** A translation whose key sorts after, and whose value sorts before, those of [first]. */
    private val second = Translation(
        languageIso = "en",
        key = "beta_key",
        value = "Yankee text"
    )

    /** Verifies that the translation properties are labeled by their translation keys, one per property. */
    @Test
    fun translationPropertiesAreLabeledByTranslationKey() = runUnitTest {
        val expected = mapOf(
            Property.KEY.name to Property.KEY.translationKey,
            Property.VALUE.name to Property.VALUE.translationKey
        )

        assertEquals(expected = expected, actual = translationProperties.toMap())
    }

    /** Verifies that a list of names gives the translation properties with those names, leaving out an unknown name. */
    @Test
    fun namesGiveTheirTranslationProperties() = runUnitTest {
        assertEquals(expected = setOf(Property.VALUE), actual = listOf(Property.VALUE.name, "UNKNOWN").toTranslationProperties().toSet())
        assertEquals(expected = Property.entries.toSet(), actual = Property.entries.map { it.name }.toTranslationProperties().toSet())
        assertEquals(expected = emptySet(), actual = listOf("UNKNOWN").toTranslationProperties().toSet())
    }

    /** Verifies that a blank search keeps every translation, whatever the searchable properties. */
    @Test
    fun blankSearchKeepsEverything() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = " ", searchableProperties = emptyList()))

        assertEquals(expected = listOf(first, second), actual = filtered)
    }

    /** Verifies that a search by key keeps the translations whose key contains it, ignoring case. */
    @Test
    fun searchByKeyKeepsTheMatchingTranslations() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "BETA", searchableProperties = listOf(Property.KEY.name)))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that a search by value keeps the translations whose value contains it, ignoring case. */
    @Test
    fun searchByValueKeepsTheMatchingTranslations() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "zulu", searchableProperties = listOf(Property.VALUE.name)))

        assertEquals(expected = listOf(first), actual = filtered)
    }

    /** Verifies that a search looks only at the searchable properties, so text found in another property keeps nothing. */
    @Test
    fun searchLooksOnlyAtTheSearchableProperties() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "zulu", searchableProperties = listOf(Property.KEY.name)))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that an unknown searchable property never matches, even when the search is in the key and the value. */
    @Test
    fun unknownSearchablePropertyNeverMatches() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "e", searchableProperties = listOf("UNKNOWN")))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that sorting by key orders the translations by their key, in ascending and in descending order. */
    @Test
    fun sortsByKeyInBothDirections() = runUnitTest {
        val ascending = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.KEY.name, sortAscending = true))
        val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.KEY.name, sortAscending = false))

        assertEquals(expected = listOf(first, second), actual = ascending)
        assertEquals(expected = listOf(second, first), actual = descending)
    }

    /** Verifies that sorting by value orders the translations by their value, in ascending and in descending order. */
    @Test
    fun sortsByValueInBothDirections() = runUnitTest {
        val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.VALUE.name, sortAscending = true))
        val descending = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.VALUE.name, sortAscending = false))

        assertEquals(expected = listOf(second, first), actual = ascending)
        assertEquals(expected = listOf(first, second), actual = descending)
    }

    /** Verifies that an unknown sort property keeps the translations in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", sortAscending = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }
}
