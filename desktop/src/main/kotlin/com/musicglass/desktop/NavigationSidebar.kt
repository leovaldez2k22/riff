package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*

/** The sidebar playlist order the owner can pick; the phone's other options need dates or artists the list has not. */
internal enum class SidebarSort(val key: String, val label: String) {
    Manual("original", "Manual ordering"), Title("title", "Title"), TitleDescending("title_z_a", "Title (Z\u2013A)");
    companion object {
        fun of(key: String): SidebarSort = entries.firstOrNull { it.key == key } ?: Manual
    }
}
