package com.musicglass.desktop

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.*

/**
 * What the search field shows once the host's copy of the words, [external], arrives. The field's own words stand when
 * the copy is one it typed earlier (a late echo) or matches; anything else came from outside and replaces them, with the
 * cursor at the end. [sent] holds the typed versions not yet echoed, oldest first.
 */
internal fun searchFieldEcho(field: TextFieldValue, sent: ArrayDeque<String>, external: String): TextFieldValue = when {
    external == field.text -> { sent.clear(); field }
    external in sent -> { while (sent.isNotEmpty() && sent.removeFirst() != external) Unit; field }
    else -> { sent.clear(); TextFieldValue(external, TextRange(external.length)) }
}
