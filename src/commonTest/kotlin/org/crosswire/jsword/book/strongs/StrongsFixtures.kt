package org.crosswire.jsword.book.strongs

import fi.sykero.kdom.Content
import fi.sykero.kdom.input.KdomBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * One verse of the fixtures shared with the tagging pipeline. [osis] is a fragment without a wrapper element, and
 * [expectedOsis] is the same fragment with the `<w>` elements added.
 */
internal class StrongsFixture(
    val name: String,
    val osis: String,
    val tokens: List<String>,
    val chk: Long,
    val tags: String,
    val expectedOsis: String,
)

internal val strongsFixtures: List<StrongsFixture> by lazy {
    Json.parseToJsonElement(strongsFixturesJson()).jsonArray.map { element ->
        val case = element.jsonObject
        fun string(key: String) = case.getValue(key).jsonPrimitive.content
        StrongsFixture(
            name = string("name"),
            osis = string("osis"),
            tokens = case.getValue("tokens").jsonArray.map { it.jsonPrimitive.content },
            chk = case.getValue("chk").jsonPrimitive.long,
            tags = string("tags"),
            expectedOsis = string("expectedOsis"),
        )
    }
}

internal fun parseFragment(osis: String): List<Content> = KdomBuilder().build("<verse>$osis</verse>").rootElement.content
