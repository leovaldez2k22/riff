package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp

/** Material rounded vector data, as used by Android SettingIcons; no icon library is added. */
internal object RiffIcons {
    val Shuffle get()=RoundedTransportIcons.Shuffle
    val Repeat get()=RoundedTransportIcons.Repeat
    val RepeatOne get()=RoundedTransportIcons.RepeatOne
    val Play:ImageVector by lazy { icon("Play","M8 6.82v10.36c0 .79.87 1.27 1.54.84l8.14-5.18c.62-.39.62-1.29 0-1.69L9.54 5.98C8.87 5.55 8 6.03 8 6.82z") }
    val Pause:ImageVector by lazy { icon("Pause","M8 19c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2v10c0 1.1.9 2 2 2zm6-12v10c0 1.1.9 2 2 2s2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2z") }
    // Owner, 21 November 2026: the phone player's Rounded FastForward and FastRewind, not skip-to-end.
    val Next:ImageVector by lazy { icon("Next","M5.58 16.89l5.77-4.07c.56-.4.56-1.24 0-1.63L5.58 7.11C4.91 6.65 4 7.12 4 7.93v8.14c0 .81.91 1.28 1.58.82zM13 7.93v8.14c0 .81.91 1.28 1.58.82l5.77-4.07c.56-.4.56-1.24 0-1.63l-5.77-4.07c-.67-.47-1.58 0-1.58.81z") }
    val Previous:ImageVector by lazy { icon("Previous","M11 16.07V7.93c0-.81-.91-1.28-1.58-.82l-5.77 4.07c-.56.4-.56 1.24 0 1.63l5.77 4.07c.67.47 1.58-.01 1.58-.81zm1.66-3.25l5.77 4.07c.66.47 1.58-.01 1.58-.82V7.93c0-.81-.91-1.28-1.58-.82l-5.77 4.07c-.57.4-.57 1.24 0 1.64z") }
    /** The phone player's lyrics and queue buttons: Rounded SpeakerNotes and FormatListBulleted. */
    val SpeakerNotes:ImageVector by lazy { icon("SpeakerNotes","M20 2H4c-1.1 0-1.99.9-1.99 2L2 22l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM7 14c-.55 0-1-.45-1-1s.45-1 1-1 1 .45 1 1-.45 1-1 1zm0-3c-.55 0-1-.45-1-1s.45-1 1-1 1 .45 1 1-.45 1-1 1zm0-3c-.55 0-1-.45-1-1s.45-1 1-1 1 .45 1 1-.45 1-1 1zm6 6h-2c-.55 0-1-.45-1-1s.45-1 1-1h2c.55 0 1 .45 1 1s-.45 1-1 1zm4-3h-6c-.55 0-1-.45-1-1s.45-1 1-1h6c.55 0 1 .45 1 1s-.45 1-1 1zm0-3h-6c-.55 0-1-.45-1-1s.45-1 1-1h6c.55 0 1 .45 1 1s-.45 1-1 1z") }
    val ListBulleted:ImageVector by lazy { icon("ListBulleted","M4 10.5c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm0-6c-.83 0-1.5.67-1.5 1.5S3.17 7.5 4 7.5 5.5 6.83 5.5 6 4.83 4.5 4 4.5zm0 12c-.83 0-1.5.68-1.5 1.5s.68 1.5 1.5 1.5 1.5-.68 1.5-1.5-.67-1.5-1.5-1.5zM8 19h12c.55 0 1-.45 1-1s-.45-1-1-1H8c-.55 0-1 .45-1 1s.45 1 1 1zm0-6h12c.55 0 1-.45 1-1s-.45-1-1-1H8c-.55 0-1 .45-1 1s.45 1 1 1zM7 6c0 .55.45 1 1 1h12c.55 0 1-.45 1-1s-.45-1-1-1H8c-.55 0-1 .45-1 1z") }
    val VolumeDown:ImageVector by lazy { icon("VolumeDown","M5 10v4c0 .55.45 1 1 1h3l3.29 3.29c.63.63 1.71.18 1.71-.71V6.41c0-.89-1.08-1.34-1.71-.71L9 9H6c-.55 0-1 .45-1 1zm11.5 2c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z") }
    val Volume:ImageVector by lazy { icon("Volume","M3 10v4c0 .55.45 1 1 1h3l3.29 3.29c.63.63 1.71.18 1.71-.71V6.41c0-.89-1.08-1.34-1.71-.71L7 9H4c-.55 0-1 .45-1 1zm13.5 2c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 4.45v.2c0 .38.25.71.6.85C17.18 6.53 19 9.06 19 12s-1.82 5.47-4.4 6.5c-.36.14-.6.47-.6.85v.2c0 .63.63 1.07 1.21.85C18.6 19.11 21 15.84 21 12s-2.4-7.11-5.79-8.4c-.58-.23-1.21.22-1.21.85z") }
    val Queue:ImageVector by lazy { icon("Queue","M14 6H4c-.55 0-1 .45-1 1s.45 1 1 1h10c.55 0 1-.45 1-1s-.45-1-1-1zm0 4H4c-.55 0-1 .45-1 1s.45 1 1 1h10c.55 0 1-.45 1-1s-.45-1-1-1zM4 16h6c.55 0 1-.45 1-1s-.45-1-1-1H4c-.55 0-1 .45-1 1s.45 1 1 1zM19 6c-1.1 0-2 .9-2 2v6.18c-.31-.11-.65-.18-1-.18-1.84 0-3.28 1.64-2.95 3.54.21 1.21 1.2 2.2 2.41 2.41 1.9.33 3.54-1.11 3.54-2.95V8h2c.55 0 1-.45 1-1s-.45-1-1-1h-2z") }
    val Lyrics:ImageVector by lazy { icon("Lyrics","M14,9c0-2.04,1.24-3.79,3-4.57V4c0-1.1-0.9-2-2-2H4C2.9,2,2.01,2.9,2.01,4L2,22l4-4h9c1.1,0,2-0.9,2-2v-2.42 C15.24,12.8,14,11.05,14,9z M10,14H6v-2h4V14z M13,11H6V9h7V11z M13,8H6V6h7V8z M20,6.18C19.69,6.07,19.35,6,19,6c-1.66,0-3,1.34-3,3c0,1.66,1.34,3,3,3s3-1.34,3-3V3h2V1h-4V6.18z") }
    /** R4.12: a past search. */
    val History:ImageVector by lazy { icon("History","M13 3c-4.97 0-9 4.03-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42C8.27 19.99 10.51 21 13 21c4.97 0 9-4.03 9-9s-4.03-9-9-9zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z") }
    /** R4.12: the arrow that puts a suggestion in the box without searching (Material's north-west arrow). */
    val PutInSearch:ImageVector by lazy { icon("PutInSearch","M6 19h12v-2H8.41l10.59-10.59L17.59 5 7 15.59V7H5v12h1z") }
    val Close:ImageVector by lazy { icon("Close","M18.3 5.71c-.39-.39-1.02-.39-1.41 0L12 10.59 7.11 5.7c-.39-.39-1.02-.39-1.41 0-.39.39-.39 1.02 0 1.41L10.59 12 5.7 16.89c-.39.39-.39 1.02 0 1.41.39.39 1.02.39 1.41 0L12 13.41l4.89 4.89c.39.39 1.02.39 1.41 0 .39-.39.39-1.02 0-1.41L13.41 12l4.89-4.89c.38-.38.38-1.02 0-1.4z") }
    val Home:ImageVector by lazy { icon("Home","M10 19v-5h4v5c0 .55.45 1 1 1h3c.55 0 1-.45 1-1v-7h1.7c.46 0 .68-.57.33-.87L12.67 3.6c-.38-.34-.96-.34-1.34 0l-8.36 7.53c-.34.3-.13.87.33.87H5v7c0 .55.45 1 1 1h3c.55 0 1-.45 1-1z") }
    val Folder:ImageVector by lazy { icon("Folder","M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z") }
    val Palette:ImageVector by lazy { icon("Palette","M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9c.83 0 1.5-.67 1.5-1.5 0-.39-.15-.74-.39-1.01-.23-.26-.38-.61-.38-.99 0-.83.67-1.5 1.5-1.5H16c2.76 0 5-2.24 5-5 0-4.42-4.03-8-9-8zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5S15.33 8 14.5 8zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z") }
    val Lock:ImageVector by lazy { icon("Lock","M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z") }
    val RemoveCircle:ImageVector by lazy { icon("RemoveCircle","M7 11v2h10v-2H7zm5-9C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z") }
    val GraphicEq:ImageVector by lazy { icon("GraphicEq","M7 18h2V6H7v12zm4 4h2V2h-2v20zm-8-8h2v-4H3v4zm12 4h2V6h-2v12zm4-8v4h2v-4h-2z") }
    val Info:ImageVector by lazy { icon("Info","M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z") }
    val Search:ImageVector by lazy { icon("Search","M15.5 14h-.79l-.28-.27c1.2-1.4 1.82-3.31 1.48-5.34-.47-2.78-2.79-5-5.59-5.34-4.23-.52-7.79 3.04-7.27 7.27.34 2.8 2.56 5.12 5.34 5.59 2.03.34 3.94-.28 5.34-1.48l.27.28v.79l4.25 4.25c.41.41 1.08.41 1.49 0 .41-.41.41-1.08 0-1.49L15.5 14zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z") }
    val Library:ImageVector by lazy { icon("Library","M20 2H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-3 5h-2v5.37c0 1.27-.9 2.44-2.16 2.6-1.69.23-3.11-1.25-2.8-2.95.2-1.1 1.18-1.95 2.3-2.02.63-.04 1.2.16 1.66.51V6c0-.55.45-1 1-1h2c.55 0 1 .45 1 1s-.45 1-1 1zM3 6c-.55 0-1 .45-1 1v13c0 1.1.9 2 2 2h13c.55 0 1-.45 1-1s-.45-1-1-1H5c-.55 0-1-.45-1-1V7c0-.55-.45-1-1-1z") }
    val Radio:ImageVector by lazy { icon("Radio","M3.24 6.15C2.51 6.43 2 7.17 2 8v12c0 1.1.9 2 2 2h16c1.11 0 2-.9 2-2V8c0-1.1-.9-2-2-2H8.3l7.43-3c.46-.19.68-.71.49-1.17-.19-.46-.71-.68-1.17-.49L3.24 6.15zM7 20c-1.66 0-3-1.34-3-3s1.34-3 3-3 3 1.34 3 3-1.34 3-3 3zm13-8h-2v-1c0-.55-.45-1-1-1s-1 .45-1 1v1H4V9c0-.55.45-1 1-1h14c.55 0 1 .45 1 1v3z") }
    val Settings:ImageVector by lazy { icon("Settings","M19.5,12c0-0.23-0.01-0.45-0.03-0.68l1.86-1.41c0.4-0.3,0.51-0.86,0.26-1.3l-1.87-3.23c-0.25-0.44-0.79-0.62-1.25-0.42 l-2.15,0.91c-0.37-0.26-0.76-0.49-1.17-0.68l-0.29-2.31C14.8,2.38,14.37,2,13.87,2h-3.73C9.63,2,9.2,2.38,9.14,2.88L8.85,5.19 c-0.41,0.19-0.8,0.42-1.17,0.68L5.53,4.96c-0.46-0.2-1-0.02-1.25,0.42L2.41,8.62c-0.25,0.44-0.14,0.99,0.26,1.3l1.86,1.41 C4.51,11.55,4.5,11.77,4.5,12s0.01,0.45,0.03,0.68l-1.86,1.41c-0.4,0.3-0.51,0.86-0.26,1.3l1.87,3.23c0.25,0.44,0.79,0.62,1.25,0.42 l2.15-0.91c0.37,0.26,0.76,0.49,1.17,0.68l0.29,2.31C9.2,21.62,9.63,22,10.13,22h3.73c0.5,0,0.93-0.38,0.99-0.88l0.29-2.31 c0.41-0.19,0.8-0.42,1.17-0.68l2.15,0.91c0.46,0.2,1,0.02,1.25-0.42l1.87-3.23c0.25-0.44,0.14-0.99-0.26-1.3l-1.86-1.41 C19.49,12.45,19.5,12.23,19.5,12z M12.04,15.5c-1.93,0-3.5-1.57-3.5-3.5s1.57-3.5,3.5-3.5s3.5,1.57,3.5,3.5S13.97,15.5,12.04,15.5z") }
    val Encore:ImageVector by lazy { icon("Encore","M19.46,8l0.79-1.75L22,5.46c0.39-0.18,0.39-0.73,0-0.91l-1.75-0.79L19.46,2c-0.18-0.39-0.73-0.39-0.91,0l-0.79,1.75 L16,4.54c-0.39,0.18-0.39,0.73,0,0.91l1.75,0.79L18.54,8C18.72,8.39,19.28,8.39,19.46,8z M11.5,9.5L9.91,6 C9.56,5.22,8.44,5.22,8.09,6L6.5,9.5L3,11.09c-0.78,0.36-0.78,1.47,0,1.82l3.5,1.59L8.09,18c0.36,0.78,1.47,0.78,1.82,0l1.59-3.5 l3.5-1.59c0.78-0.36,0.78-1.47,0-1.82L11.5,9.5z M18.54,16l-0.79,1.75L16,18.54c-0.39,0.18-0.39,0.73,0,0.91l1.75,0.79L18.54,22 c0.18,0.39,0.73,0.39,0.91,0l0.79-1.75L22,19.46c0.39-0.18,0.39-0.73,0-0.91l-1.75-0.79L19.46,16 C19.28,15.61,18.72,15.61,18.54,16z") }
    /** Full player like: the mobile reference's outlined star. */
    val Star:ImageVector by lazy { icon("Star","M22 9.24l-7.19-.62L12 2 9.19 8.62 2 9.24l5.46 4.73L5.82 21 12 17.27 18.18 21l-1.63-7.03L22 9.24zM12 15.4l-3.76 2.27 1-4.28-3.32-2.88 4.38-.38L12 6.1l1.71 4.04 4.38.38-3.32 2.88 1 4.28L12 15.4z") }
    val StarFilled:ImageVector by lazy { icon("StarFilled","M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z") }
    val Phone:ImageVector by lazy { icon("Phone","M17 1.01L7 1c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-1.99-2-1.99zM17 19H7V5h10v14z") }
    val Headphones:ImageVector by lazy { icon("Headphones","M12 1a9 9 0 0 0-9 9v7c0 1.66 1.34 3 3 3h3v-8H5v-2c0-3.87 3.13-7 7-7s7 3.13 7 7v2h-4v8h3c1.66 0 3-1.34 3-3v-7a9 9 0 0 0-9-9z") }
    val More:ImageVector by lazy { icon("More","M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z") }
    val MoreHoriz:ImageVector by lazy { icon("MoreHoriz","M6 10c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm12 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm-6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z") }
    val Download:ImageVector by lazy { icon("Download","M16.59,9H15V4c0-0.55-0.45-1-1-1h-4C9.45,3,9,3.45,9,4v5H7.41c-0.89,0-1.34,1.08-0.71,1.71l4.59,4.59 c0.39,0.39,1.02,0.39,1.41,0l4.59-4.59C17.92,10.08,17.48,9,16.59,9z M5,19c0,0.55,0.45,1,1,1h12c0.55,0,1-0.45,1-1s-0.45-1-1-1H6 C5.45,18,5,18.45,5,19z") }
    val Open:ImageVector by lazy { icon("Open","M18 19H6c-.55 0-1-.45-1-1V6c0-.55.45-1 1-1h5c.55 0 1-.45 1-1s-.45-1-1-1H5c-1.11 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2v-6c0-.55-.45-1-1-1s-1 .45-1 1v5c0 .55-.45 1-1 1zM14 4c0 .55.45 1 1 1h2.59l-9.13 9.13c-.39.39-.39 1.02 0 1.41.39.39 1.02.39 1.41 0L19 6.41V9c0 .55.45 1 1 1s1-.45 1-1V4c0-.55-.45-1-1-1h-5c-.55 0-1 .45-1 1z") }
    val Add:ImageVector by lazy { icon("Add","M18 13h-5v5c0 .55-.45 1-1 1s-1-.45-1-1v-5H6c-.55 0-1-.45-1-1s.45-1 1-1h5V6c0-.55.45-1 1-1s1 .45 1 1v5h5c.55 0 1 .45 1 1s-.45 1-1 1z") }
    val Back:ImageVector by lazy { icon("Back","M19 11H7.83l4.88-4.88c.39-.39.39-1.03 0-1.42-.39-.39-1.02-.39-1.41 0l-6.59 6.59c-.39.39-.39 1.02 0 1.41l6.59 6.59c.39.39 1.02.39 1.41 0 .39-.39.39-1.02 0-1.41L7.83 13H19c.55 0 1-.45 1-1s-.45-1-1-1z") }
    val Maximize:ImageVector by lazy { icon("Maximize","M6 14c-.55 0-1 .45-1 1v3c0 .55.45 1 1 1h3c.55 0 1-.45 1-1s-.45-1-1-1H7v-2c0-.55-.45-1-1-1zm0-4c.55 0 1-.45 1-1V7h2c.55 0 1-.45 1-1s-.45-1-1-1H6c-.55 0-1 .45-1 1v3c0 .55.45 1 1 1zm11 7h-2c-.55 0-1 .45-1 1s.45 1 1 1h3c.55 0 1-.45 1-1v-3c0-.55-.45-1-1-1s-1 .45-1 1v2zM14 6c0 .55.45 1 1 1h2v2c0 .55.45 1 1 1s1-.45 1-1V6c0-.55-.45-1-1-1h-3c-.55 0-1 .45-1 1z") }
    val Restore:ImageVector by lazy { icon("Restore","M6 16h2v2c0 .55.45 1 1 1s1-.45 1-1v-3c0-.55-.45-1-1-1H6c-.55 0-1 .45-1 1s.45 1 1 1zm2-8H6c-.55 0-1 .45-1 1s.45 1 1 1h3c.55 0 1-.45 1-1V6c0-.55-.45-1-1-1s-1 .45-1 1v2zm7 11c.55 0 1-.45 1-1v-2h2c.55 0 1-.45 1-1s-.45-1-1-1h-3c-.55 0-1 .45-1 1v3c0 .55.45 1 1 1zm1-11V6c0-.55-.45-1-1-1s-1 .45-1 1v3c0 .55.45 1 1 1h3c.55 0 1-.45 1-1s-.45-1-1-1h-2z") }
    val Refresh:ImageVector by lazy {icon("Refresh","M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-8 8s3.57 8 8 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z")}
    val Account:ImageVector by lazy {icon("Account","M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")}
    val Logo:ImageVector by lazy { icon("RiffLogo",LogoData,108f) }
    private const val LogoData="M27,49 C37,57 43,41 51,34 C61,25 71,30 78,41 C66,34 61,43 53,51 C43,61 34,60 27,49 Z M29,64 C41,73 47,59 55,52 C66,41 76,46 81,56 C68,49 64,63 56,70 C46,80 36,76 29,64 Z"
    val Podcasts:ImageVector by lazy { icon("Podcasts","M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.91-3c-.49 0-.9.36-.98.85C16.52 14.2 14.47 16 12 16s-4.52-1.8-4.93-4.15c-.08-.49-.49-.85-.98-.85-.61 0-1.09.54-1 1.14.49 3 2.89 5.35 5.91 5.78V20c0 .55.45 1 1 1s1-.45 1-1v-2.08c3.02-.43 5.42-2.78 5.91-5.78.1-.6-.39-1.14-1-1.14z") }
    val Mini:ImageVector by lazy { icon("Mini","M18 11h-6c-.55 0-1 .45-1 1v4c0 .55.45 1 1 1h6c.55 0 1-.45 1-1v-4c0-.55-.45-1-1-1zm5 8V4.98C23 3.88 22.1 3 21 3H3c-1.1 0-2 .88-2 1.98V19c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2zm-3 .02H4c-.55 0-1-.45-1-1V5.97c0-.55.45-1 1-1h16c.55 0 1 .45 1 1v12.05c0 .55-.45 1-1 1z") }
    /** Audit T1: the dash is centred on y = 12, the middle of the 24-unit box, like Maximize and Close. */
    val Minimize:ImageVector by lazy { icon("Minimize","M7 11h10c.55 0 1 .45 1 1s-.45 1-1 1H7c-.55 0-1-.45-1-1s.45-1 1-1z") }
    val Check:ImageVector by lazy { icon("Check","M9 16.17L5.53 12.7c-.39-.39-1.02-.39-1.41 0-.39.39-.39 1.02 0 1.41l4.18 4.18c.39.39 1.02.39 1.41 0L20.29 7.71c.39-.39.39-1.02 0-1.41-.39-.39-1.02-.39-1.41 0L9 16.17z") }
    /** The Songs table's sort direction markers (Material rounded arrow_drop_up/down). */
    val ArrowUp:ImageVector by lazy { icon("ArrowUp","M7 14l5-5 5 5z") }
    val ArrowDown:ImageVector by lazy { icon("ArrowDown","M7 10l5 5 5-5z") }
    val TriangleUp:ImageVector by lazy { icon("TriangleUp","M5 1l4 6H1z",10f) }
    val TriangleDown:ImageVector by lazy { icon("TriangleDown","M5 9 1 3h8z",10f) }
    /** Redesign v2 05-library.html icons: Drift field honeycomb, Library list, Encore bars, Song note. */
    val DriftField:ImageVector by lazy {
        icon(
            "DriftField",
            "M7 4a3 3 0 1 0 0 6 3 3 0 1 0 0-6zM17 4a3 3 0 1 0 0 6 3 3 0 1 0 0-6zM12 12.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 1 0 0-7.2zM4 14a2 2 0 1 0 0 4 2 2 0 1 0 0-4zM20 14a2 2 0 1 0 0 4 2 2 0 1 0 0-4z",
        )
    }
    val LibraryList:ImageVector by lazy {
        icon(
            "LibraryList",
            "M4.7 4.5h2.6c.66 0 1.2.54 1.2 1.2v2.6c0 .66-.54 1.2-1.2 1.2H4.7c-.66 0-1.2-.54-1.2-1.2V5.7c0-.66.54-1.2 1.2-1.2zM4.7 14.5h2.6c.66 0 1.2.54 1.2 1.2v2.6c0 .66-.54 1.2-1.2 1.2H4.7c-.66 0-1.2-.54-1.2-1.2v-2.6c0-.66.54-1.2 1.2-1.2zM12 6h8.5a1 1 0 0 1 0 2H12a1 1 0 0 1 0-2zM12 16h8.5a1 1 0 0 1 0 2H12a1 1 0 0 1 0-2z",
        )
    }
    val EncoreBars:ImageVector by lazy {
        icon(
            "EncoreBars",
            "M5.2 12h1c.66 0 1.2.54 1.2 1.2v5.6c0 .66-.54 1.2-1.2 1.2h-1c-.66 0-1.2-.54-1.2-1.2v-5.6c0-.66.54-1.2 1.2-1.2zM11.5 6h1c.66 0 1.2.54 1.2 1.2v11.6c0 .66-.54 1.2-1.2 1.2h-1c-.66 0-1.2-.54-1.2-1.2V7.2c0-.66.54-1.2 1.2-1.2zM17.8 9h1c.66 0 1.2.54 1.2 1.2v8.6c0 .66-.54 1.2-1.2 1.2h-1c-.66 0-1.2-.54-1.2-1.2v-8.6c0-.66.54-1.2 1.2-1.2z",
        )
    }
    val MusicNote:ImageVector by lazy {
        icon("MusicNote","M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z")
    }
    /** Redesign v2 14-this-pc.html icons: FolderPlus, Drive, AlbumDisc, Tag, EyeOff, PlayNext. */
    val FolderPlus:ImageVector by lazy {
        icon("FolderPlus","M20 6h-8l-2-2H4c-1.11 0-1.99.89-1.99 2L2 18c0 1.11.89 2 2 2h16c1.11 0 2-.89 2-2V8c0-1.11-.89-2-2-2zm-1 8h-3v3h-2v-3h-3v-2h3V9h2v3h3v2z")
    }
    val Drive:ImageVector by lazy {
        icon("Drive","M19.35 12.04L17.4 6.2C17.13 5.48 16.45 5 15.69 5H8.31c-.76 0-1.44.48-1.71 1.2L4.65 12.04C4.24 12.4 4 12.92 4 13.5V18c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2v-4.5c0-.58-.24-1.1-.65-1.46zM8.31 7h7.38l1.33 4H6.98l1.33-4zM18 18H6v-4h12v4zm-3-3h2v2h-2v-2z")
    }
    val AlbumDisc:ImageVector by lazy {
        icon("AlbumDisc","M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z")
    }
    val Tag:ImageVector by lazy {
        icon("Tag","M21.41 11.58l-9-9C12.05 2.22 11.55 2 11 2H4c-1.1 0-2 .9-2 2v7c0 .55.22 1.05.59 1.42l9 9c.36.36.86.58 1.41.58.55 0 1.05-.22 1.41-.59l7-7c.37-.36.59-.86.59-1.41 0-.55-.23-1.06-.59-1.42zM5.5 7C4.67 7 4 6.33 4 5.5S4.67 4 5.5 4 7 4.67 7 5.5 6.33 7 5.5 7z")
    }
    val EyeOff:ImageVector by lazy {
        icon("EyeOff","M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z")
    }
    val PlayNext:ImageVector by lazy {
        icon("PlayNext","M4 6h11v2H4V6zm0 5h11v2H4v-2zm0 5h7v2H4v-2zm11-1l5 3.5-5 3.5V15z")
    }
    /** Redesign v2 13-downloads.html Trash / bin icon for Remove download. */
    val Trash:ImageVector by lazy {
        icon("Trash","M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM8 9h8v10H8V9zm7.5-5l-1-1h-5l-1 1H5v2h14V4h-3.5z")
    }
    /** Redesign v2 07-playlist.html Edit / pen icon for Rename playlist. */
    val Edit:ImageVector by lazy {
        icon("Edit","M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34a.9959.9959 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z")
    }
    /** Redesign v2 10-player.html two-bar queue drag handle. */
    val DragHandle:ImageVector by lazy {
        icon("DragHandle","M5 8h14a1 1 0 0 1 0 2H5a1 1 0 0 1 0-2zm0 6h14a1 1 0 0 1 0 2H5a1 1 0 0 1 0-2z")
    }
    /** Redesign v2 19-wifi-sync.html Wi-Fi waves and Copy icons. */
    val Wifi:ImageVector by lazy {
        icon("Wifi","M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3c-1.65-1.66-4.34-1.66-6 0zm-4-4l2 2c2.76-2.76 7.24-2.76 10 0l2-2C15.14 9.14 8.87 9.14 5 13z")
    }
    val Copy:ImageVector by lazy {
        icon("Copy","M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z")
    }
    /** Redesign v2 16-video.html Captions (CC) and Theater screen icons. */
    val Captions:ImageVector by lazy {
        icon("Captions","M19 4H5c-1.11 0-2 .9-2 2v12c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm-8 7H9.5v-.5h-2v3h2V13H11v1c0 .55-.45 1-1 1H7c-.55 0-1-.45-1-1v-4c0-.55.45-1 1-1h3c.55 0 1 .45 1 1v1zm7 0h-1.5v-.5h-2v3h2V13H18v1c0 .55-.45 1-1 1h-3c-.55 0-1-.45-1-1v-4c0-.55.45-1 1-1h3c.55 0 1 .45 1 1v1z")
    }
    val Theater:ImageVector by lazy {
        icon("Theater","M19 6H5c-1.1 0-2 .9-2 2v8c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm0 10H5V8h14v8z")
    }
    /** Recovery R3.8: the lyrics panel's tools (timing, romanisation, translation, sharing). */
    val Timer:ImageVector by lazy { icon("Timer","M15 1H9v2h6V1zm-4 13h2V8h-2v6zm8.03-6.61l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42C16.07 4.74 14.12 4 12 4c-4.97 0-9 4.03-9 9s4.03 9 9 9 9-4.03 9-9c0-2.12-.74-4.07-1.97-5.61zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z") }
    val Romanize:ImageVector by lazy { icon("Romanize","M2.5 4v3h5v12h3V7h5V4h-13zm19 5h-9v3h3v7h3v-7h3V9z") }
    val Translate:ImageVector by lazy { icon("Translate","M12.87 15.07l-2.54-2.51.03-.03c1.74-1.94 2.98-4.17 3.71-6.53H17V4h-7V2H8v2H1v1.99h11.17C11.5 7.92 10.44 9.75 9 11.35 8.07 10.32 7.3 9.19 6.69 8h-2c.73 1.63 1.73 3.17 2.98 4.56l-5.09 5.02L4 19l5-5 3.11 3.11.76-2.04zM18.5 10h-2L12 22h2l1.12-3h4.75L21 22h2l-4.5-12zm-2.62 7l1.62-4.33L19.12 17h-3.24z") }
    val Share:ImageVector by lazy { icon("Share","M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92 1.61 0 2.92-1.31 2.92-2.92s-1.31-2.92-2.92-2.92z") }
    /** Recovery R3.9: the shelf paging arrows (Material rounded chevron_left/right). */
    val ChevronLeft:ImageVector by lazy { icon("ChevronLeft","M15.41 7.41 14 6l-6 6 6 6 1.41-1.41L10.83 12z") }
    val ChevronRight:ImageVector by lazy { icon("ChevronRight","M10 6 8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z") }
    val ChevronDown:ImageVector by lazy { icon("ChevronDown","M7.41 8.59 12 13.17l4.59-4.58L18 10l-6 6-6-6z") }
    val Pin:ImageVector by lazy { icon("Pin","M15 3l6 6-2 1-3 3 .5 5-1.5 1.5-4-4-5 5-1-1 5-5-4-4L7.5 9l5 .5 3-3z") }
    /** Recovery R3.10: the title bar's history buttons (Material rounded arrow_back/forward). */
    /** Audit T2: Back's rounded arrow mirrored across x = 12, so the pair are one shape. */
    val Forward:ImageVector by lazy { icon("Forward","M5 11H16.17l-4.88-4.88c-.39-.39-.39-1.03 0-1.42.39-.39 1.02-.39 1.41 0l6.59 6.59c.39.39.39 1.02 0 1.41l-6.59 6.59c-.39.39-1.02.39-1.41 0-.39-.39-.39-1.02 0-1.41L16.17 13H5c-.55 0-1-.45-1-1s.45-1 1-1z") }
    /** Owner, 16 November 2026: like is a heart everywhere, not the phone's star (the geometry lives in RiffHeartPaths.kt). */
    /** Recovery R4.6: the sidebar's playlist sort control (Material rounded sort). */
    /** Owner, 9 December 2026: the episode player's back 15 / forward 30 (the phone's Material rounded replay). */
    val Replay:ImageVector by lazy { icon("Replay","M12 5V2.21c0-.45-.54-.67-.85-.35l-3.8 3.79c-.2.2-.2.51 0 .71l3.79 3.79c.32.31.86.09.86-.36V7c3.73 0 6.68 3.42 5.86 7.29-.47 2.27-2.31 4.1-4.57 4.57-3.57.75-6.75-1.7-7.23-5.01-.07-.48-.49-.85-.98-.85-.6 0-1.08.53-1 1.13.62 4.39 4.8 7.64 9.53 6.72 3.12-.61 5.63-3.12 6.24-6.24C20.84 9.48 16.94 5 12 5z") }
    /** Owner, 9 December 2026: the episode picture's full-screen button (Material rounded fullscreen). */
    val FullscreenExit:ImageVector by lazy { icon("FullscreenExit","M5 16h3v3h2v-5H5v2zm3-8H5v2h5V5H8v3zm6 11h2v-3h3v-2h-5v5zm2-11V5h-2v5h5V8h-3z") }
    val Fullscreen:ImageVector by lazy { icon("Fullscreen","M6 14c-.55 0-1 .45-1 1v3c0 .55.45 1 1 1h3c.55 0 1-.45 1-1s-.45-1-1-1H7v-2c0-.55-.45-1-1-1zm0-4c.55 0 1-.45 1-1V7h2c.55 0 1-.45 1-1s-.45-1-1-1H6c-.55 0-1 .45-1 1v3c0 .55.45 1 1 1zm11 7h-2c-.55 0-1 .45-1 1s.45 1 1 1h3c.55 0 1-.45 1-1v-3c0-.55-.45-1-1-1s-1 .45-1 1v2zM14 6c0 .55.45 1 1 1h2v2c0 .55.45 1 1 1s1-.45 1-1V6c0-.55-.45-1-1-1h-3c-.55 0-1 .45-1 1z") }
    val Sort:ImageVector by lazy { icon("Sort","M3 18h6v-2H3v2zM3 6v2h18V6H3zm0 7h12v-2H3v2z") }
    /** R4.8 owner fix: Sing has its own glyph, separate from Lyrics (Material rounded mic). */
    val Sing:ImageVector by lazy { icon("Sing","M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.91-3c-.49 0-.9.36-.98.85C16.52 14.2 14.47 16 12 16s-4.52-1.8-4.93-4.15c-.08-.49-.49-.85-.98-.85-.61 0-1.09.54-1 1.14.49 3 2.89 5.35 5.91 5.78V20c0 .55.45 1 1 1s1-.45 1-1v-2.08c3.02-.43 5.42-2.78 5.91-5.78.1-.6-.39-1.14-1-1.14z") }
    /** R4.8: Cast, for the full player output row (Material rounded cast). */
    /** The player bar's "open the full player" arrow (Material rounded expand_less). */
    val ExpandUp:ImageVector by lazy { icon("ExpandUp","M7.41 15.41 12 10.83l4.59 4.58L18 14l-6-6-6 6z") }
    val Computer:ImageVector by lazy { icon("Computer","M20 18c1.1 0 1.99-.9 1.99-2L22 6c0-1.1-.9-2-2-2H4c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2H0v2h24v-2h-4zM4 6h16v10H4V6z") }
    val Cast:ImageVector by lazy { icon("Cast","M1 18v3h3c0-1.66-1.34-3-3-3zm0-4v2c2.76 0 5 2.24 5 5h2c0-3.87-3.13-7-7-7zm0-4v2c4.97 0 9 4.03 9 9h2c0-6.08-4.93-11-11-11zm20-7H3c-1.1 0-2 .9-2 2v3h2V5h18v14h-7v2h7c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2z") }
    /** Broadcast radio waves (Material sensors) used on Mood/Genre mix and Artist radio pills. */
    val RadioWaves:ImageVector by lazy { icon("RadioWaves","M7.76 16.24C6.67 15.16 6 13.66 6 12s.67-3.16 1.76-4.24l1.42 1.42C8.45 9.9 8 10.9 8 12s.45 2.1 1.17 2.83l-1.41 1.41zm8.48 0C17.33 15.16 18 13.66 18 12s-.67-3.16-1.76-4.24l-1.42 1.42C15.55 9.9 16 10.9 16 12s-.45 2.1-1.17 2.83l1.41 1.41zM12 10c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm8 2c0 2.21-.9 4.21-2.35 5.65l1.42 1.42C20.88 17.26 22 14.76 22 12s-1.12-5.26-2.93-7.07l-1.42 1.42C19.1 7.79 20 9.79 20 12zM6.35 6.35L4.93 4.93C3.12 6.74 2 9.24 2 12s1.12 5.26 2.93 7.07l1.42-1.42C4.9 16.21 4 14.21 4 12s.9-4.21 2.35-5.65z") }
    val like:ImageVector by lazy { icon("Like",RiffHeartOutlineData) }
    val likeFilled:ImageVector by lazy { icon("LikeFilled",RiffHeartFilledData) }
    /** Audit T3: the launcher ribbon cropped to its drawn square (x = 27..81 of 108), for the title bar. */
    val LogoMark:ImageVector by lazy {
        ImageVector.Builder("RiffLogoMark",RiffSpace.icon,RiffSpace.icon,LogoCrop,LogoCrop)
            .addGroup(translationX=-LogoLeft,translationY=-LogoTop)
            .addPath(pathData=PathParser().parsePathString(LogoData).toNodes(),fill=SolidColor(Color.White))
            .clearGroup().build()
    }
    private const val LogoLeft=27f
    private const val LogoTop=26f
    private const val LogoCrop=54f
    private fun icon(name:String,data:String,viewport:Float=24f):ImageVector =
        ImageVector.Builder(name,RiffSpace.icon,RiffSpace.icon,viewport,viewport)
            .addPath(pathData=PathParser().parsePathString(data).toNodes(),fill=SolidColor(Color.White)).build()
    fun route(route:WorkspaceRoute)=when(route) {
        WorkspaceRoute.Home->Home;WorkspaceRoute.Search->Search;WorkspaceRoute.Library->Library
        WorkspaceRoute.Podcasts->Podcasts;WorkspaceRoute.Radio->Radio;WorkspaceRoute.Settings->Settings
        WorkspaceRoute.Account,WorkspaceRoute.SignIn->Account;WorkspaceRoute.Encore->Encore;WorkspaceRoute.Downloads->Download
        WorkspaceRoute.Diagnostics->Settings;WorkspaceRoute.ThisPc->Folder;WorkspaceRoute.History->History
        WorkspaceRoute.WifiSync->Phone;WorkspaceRoute.Charts->Encore;WorkspaceRoute.Browse->Search
        WorkspaceRoute.VideoPlayer->Play;else->Library
    }
    /** 0.50.0 Phase 2.2 (T4.2): the two-tone player family (`ui/kit/PlayerIcons.kt`), kept apart from the Material names. */
    val TwoToneLyrics get()=PlayerIcons.Lyrics
    val TwoToneQueue get()=PlayerIcons.Queue
    val TwoTonePhone get()=PlayerIcons.Phone
    val TwoToneSpeaker get()=PlayerIcons.Speaker
    val TwoToneHeadphones get()=PlayerIcons.Headphones
    val TwoToneWirelessEarphones get()=PlayerIcons.WirelessEarphones
    val TwoToneWiredEarphones get()=PlayerIcons.WiredEarphones
    val TwoToneLaptop get()=PlayerIcons.Laptop
    val TwoToneTv get()=PlayerIcons.Tv
    val TwoToneCast get()=PlayerIcons.Cast

    /** Phone SettingIcons.kt ON/OFF icon pairs (Material Rounded vector paths). */
    val ShuffleOn:ImageVector by lazy { icon("ShuffleOn","M21 1H3c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V3c0-1.1-.9-2-2-2zM5.41 4L10.59 9.18 9.18 10.59 4 5.41 5.41 4zM20 20h-5.5l2.05-2.05-3.13-3.13 1.41-1.41 3.13 3.13L20 14.5V20zm0-10.5l-2.04-2.04L5.41 20 4 18.59 16.54 6.04 14.5 4H20v5.5z") }
    val VolumeOff:ImageVector by lazy { icon("VolumeOff","M3.63 3.63a.996.996 0 0 0 0 1.41L7.29 8.7 7 9H4c-.55 0-1 .45-1 1v4c0 .55.45 1 1 1h3l3.29 3.29c.63.63 1.71.18 1.71-.71v-4.17l4.18 4.18c-.49.37-1.02.68-1.6.91-.36.15-.58.53-.58.92 0 .72.73 1.18 1.39.91.8-.33 1.55-.77 2.22-1.31l1.34 1.34a.996.996 0 1 0 1.41-1.41L5.05 3.63a.996.996 0 0 0-1.42 0zM19 12c0 .82-.15 1.61-.41 2.34l1.53 1.53c.56-1.17.88-2.48.88-3.87 0-3.83-2.4-7.11-5.78-8.4-.59-.23-1.22.23-1.22.86v.19c0 .38.25.71.61.85C17.18 6.54 19 9.06 19 12zm-8.71-6.29l-.17.17L12 7.76V6.41c0-.89-1.08-1.33-1.71-.7zM16.5 12A4.5 4.5 0 0 0 14 7.97v1.79l2.48 2.48c.01-.08.02-.16.02-.24z") }
    val Compress:ImageVector by lazy { icon("Compress","M4 10c0 .55.45 1 1 1h14c.55 0 1-.45 1-1s-.45-1-1-1H5c-.55 0-1 .45-1 1zm14.71-5.29a.996.996 0 0 0-1.41 0L13 9V2c0-.55-.45-1-1-1s-1 .45-1 1v7L6.71 4.71a.996.996 0 1 0-1.41 1.41L11.29 12.1a1 1 0 0 0 1.42 0l5.99-5.99c.39-.38.39-1.02.01-1.4zM5 14c-.55 0-1 .45-1 1s.45 1 1 1h14c.55 0 1-.45 1-1s-.45-1-1-1H5zm6.29 2.29l-5.99 5.99a.996.996 0 1 0 1.41 1.41L11 19.41V22c0 .55.45 1 1 1s1-.45 1-1v-2.59l4.29 4.29a.996.996 0 1 0 1.41-1.41l-5.99-5.99a.996.996 0 0 0-1.42-.01z") }
    val SkipNext:ImageVector by lazy { icon("SkipNext","M7.58 16.89l5.77-4.07c.56-.4.56-1.24 0-1.63L7.58 7.11C6.91 6.65 6 7.12 6 7.93v8.14c0 .81.91 1.28 1.58.82zM16 7v10c0 .55.45 1 1 1s1-.45 1-1V7c0-.55-.45-1-1-1s-1 .45-1 1z") }
    val ContentCut:ImageVector by lazy { icon("ContentCut","M9.64 7.64c.23-.5.36-1.05.36-1.64 0-2.21-1.79-4-4-4S2 3.79 2 6s1.79 4 4 4c.59 0 1.14-.13 1.64-.36L10 12l-2.36 2.36C7.14 14.13 6.59 14 6 14c-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4c0-.59-.13-1.14-.36-1.64L12 14l7 7h3v-1L9.64 7.64zM6 8c-1.1 0-2-.89-2-2s.9-2 2-2 2 .89 2 2-.9 2-2 2zm0 12c-1.1 0-2-.89-2-2s.9-2 2-2 2 .89 2 2-.9 2-2 2zm6-7.5c-.28 0-.5-.22-.5-.5s.22-.5.5-.5.5.22.5.5-.22.5-.5.5zM19 3l-6 6 2 2 7-7V3h-3z") }
    val HorizontalRule:ImageVector by lazy { icon("HorizontalRule","M19 13H5c-.55 0-1-.45-1-1s.45-1 1-1h14c.55 0 1 .45 1 1s-.45 1-1 1z") }
    val BlurOn:ImageVector by lazy { icon("BlurOn","M6 13c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0 4c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0-8c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm-3 .5c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zM6 5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm15 5.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zM14 7c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm0-3.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm-11 10c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zm7 7c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zm0-17c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zM10 7c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm0 5.5c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm8 .5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0 4c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0-8c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0-4c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm3 8.5c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zM14 17c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0 3.5c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zm-4-12c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm0 8.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm4-4.5c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm0-4c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5z") }
    val BlurOff:ImageVector by lazy { icon("BlurOff","M14 7c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm-.2 4.48l.2.02c.83 0 1.5-.67 1.5-1.5s-.67-1.5-1.5-1.5-1.5.67-1.5 1.5l.02.2c.09.67.61 1.19 1.28 1.28zM14 3.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm-4 0c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm8 3.5c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm0 4c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm3-.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm-3 4.5c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm3-.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zM10 7c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zM3 10.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm3 .5c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm-3 3.5c.28 0 .5-.22.5-.5s-.22-.5-.5-.5-.5.22-.5.5.22.5.5.5zm3 .5c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm0 4c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1zm4-5.5c-.83 0-1.5.67-1.5 1.5s.67 1.5 1.5 1.5 1.5-.67 1.5-1.5-.67-1.5-1.5-1.5zm0 4.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zm0 2.5c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zm4 0c-.28 0-.5.22-.5.5s.22.5.5.5.5-.22.5-.5-.22-.5-.5-.5zm0-2.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1zM3.21 3.21a.996.996 0 0 0 0 1.41l16.17 16.17a.996.996 0 1 0 1.41-1.41L4.62 3.21a.996.996 0 0 0-1.41 0z") }
    val SlowMotionVideo:ImageVector by lazy { icon("SlowMotionVideo","M13.05 9.79L10 7.5v9l3.05-2.29L16 12l-2.95-2.21zm0 0L10 7.5v9l3.05-2.29L16 12l-2.95-2.21zM11 4.07V2.05c-2.01.2-3.84 1-5.32 2.21L7.1 5.69A7.94 7.94 0 0 1 11 4.07zM5.69 7.1L4.26 5.68C3.05 7.16 2.25 8.99 2.05 11h2.02c.18-1.46.76-2.79 1.62-3.9zM4.07 13H2.05c.2 2.01 1 3.84 2.21 5.32l1.43-1.43A7.88 7.88 0 0 1 4.07 13zm1.61 6.74C7.16 20.95 9 21.75 11 21.95v-2.02a7.94 7.94 0 0 1-3.9-1.61l-1.42 1.42zM22 12c0 5.16-3.92 9.42-8.95 9.95v-2.02C16.97 19.41 20 16.05 20 12s-3.03-7.41-6.95-7.93V2.05C18.08 2.58 22 6.84 22 12z") }
    val PlayCircle:ImageVector by lazy { icon("PlayCircle","M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm-2 13.5v-7c0-.41.47-.65.8-.4l4.67 3.5c.27.2.27.6 0 .8l-4.67 3.5c-.33.25-.8.01-.8-.4z") }
    val MotionPhotosOff:ImageVector by lazy { icon("MotionPhotosOff","M2.81 2.81a.996.996 0 0 0-1.41 1.41l2.27 2.27A9.93 9.93 0 0 0 2 12c0 5.52 4.48 10 10 10 2.05 0 3.96-.62 5.55-1.68l2.24 2.24a.996.996 0 1 0 1.41-1.41L2.81 2.81zM12 20c-4.41 0-8-3.59-8-8 0-1.48.41-2.86 1.12-4.06l10.94 10.94A7.92 7.92 0 0 1 12 20zm8-8c0 1.48-.41 2.86-1.12 4.06l1.46 1.46A9.93 9.93 0 0 0 22 12c0-5.52-4.48-10-10-10-2.05 0-3.96.62-5.55 1.68l1.46 1.46A7.92 7.92 0 0 1 12 4c4.41 0 8 3.59 8 8z") }
    val MotionPhotosOn:ImageVector by lazy { icon("MotionPhotosOn","M2.88 7.88l1.54 1.54C4.15 10.23 4 11.1 4 12c0 4.41 3.59 8 8 8s8-3.59 8-8-3.59-8-8-8c-.9 0-1.77.15-2.58.42L7.89 2.89C9.15 2.32 10.54 2 12 2c5.52 0 10 4.48 10 10s-4.48 10-10 10S2 17.52 2 12c0-1.46.32-2.85.88-4.12zM7 5.5C7 6.33 6.33 7 5.5 7S4 6.33 4 5.5 4.67 4 5.5 4 7 4.67 7 5.5z") }
    val Contrast:ImageVector by lazy { icon("Contrast","M12 22c5.52 0 10-4.48 10-10S17.52 2 12 2 2 6.48 2 12s4.48 10 10 10zm1-17.93c3.94.49 7 3.85 7 7.93s-3.05 7.44-7 7.93V4.07z") }
    val Opacity:ImageVector by lazy { icon("Opacity","M17.66 8L12 2.35 6.34 8C4.78 9.56 4 11.64 4 13.64s.78 4.11 2.34 5.67 3.61 2.35 5.66 2.35 4.1-.79 5.66-2.35S20 15.64 20 13.64 19.22 9.56 17.66 8zM6 14c.01-2 .62-3.27 1.76-4.4L12 5.27l4.24 4.38C17.38 10.77 17.99 12 18 14H6z") }
    val SubtitlesOff:ImageVector by lazy { icon("SubtitlesOff","M20 4H6.83l8 8H18v2h-1.17l4.9 4.9c.15-.28.27-.58.27-.9V6c0-1.1-.9-2-2-2zM2.04 3.45a.996.996 0 0 0 0 1.41L3.17 6H2v12c0 1.1.9 2 2 2h13.17l2.97 2.97a.996.996 0 1 0 1.41-1.41L3.45 3.45a.996.996 0 0 0-1.41 0zM4 12h4v2H4v-2zm10 4v2H4v-2h10z") }
    val SearchOff:ImageVector by lazy { icon("SearchOff","M15.5 14h-.79l-.28-.27a6.5 6.5 0 0 0 1.48-5.34c-.47-2.78-2.79-5-5.59-5.34a6.5 6.5 0 0 0-5.34 1.48l1.44 1.44A4.5 4.5 0 0 1 14 9.5c0 .88-.26 1.7-.7 2.39l1.46 1.46.27-.28h.79l4.25 4.25a1.05 1.05 0 1 1-1.49 1.49L15.5 14zM2.81 2.81a.996.996 0 0 0-1.41 1.41l2.58 2.58A6.5 6.5 0 0 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l4.86 4.86a.996.996 0 1 0 1.41-1.41L2.81 2.81zM9.5 14A4.5 4.5 0 0 1 5 9.5c0-.88.26-1.7.7-2.39l6.19 6.19c-.69.44-1.51.7-2.39.7z") }
    val DataSaverOn:ImageVector by lazy { icon("DataSaverOn","M11 8v3H8v2h3v3h2v-3h3v-2h-3V8h-2zm2-5.95v3.03c3.39.49 6 3.39 6 6.92 0 .9-.18 1.75-.48 2.54l2.6 1.53c.56-1.24.88-2.62.88-4.07 0-5.18-3.95-9.45-9-9.95zM12 19c-3.87 0-7-3.13-7-7 0-3.53 2.61-6.43 6-6.92V2.05c-5.06.5-9 4.76-9 9.95 0 5.52 4.47 10 9.99 10 3.31 0 6.24-1.61 8.06-4.09l-2.6-1.53C16.17 17.98 14.21 19 12 19z") }
    val DataSaverOff:ImageVector by lazy { icon("DataSaverOff","M13 2.05v3.03c3.39.49 6 3.39 6 6.92 0 .9-.18 1.75-.48 2.54l2.6 1.53c.56-1.24.88-2.62.88-4.07 0-5.18-3.95-9.45-9-9.95zM12 19c-3.87 0-7-3.13-7-7 0-3.53 2.61-6.43 6-6.92V2.05c-5.06.5-9 4.76-9 9.95 0 5.52 4.47 10 9.99 10 3.31 0 6.24-1.61 8.06-4.09l-2.6-1.53C16.17 17.98 14.21 19 12 19z") }
    val Bluetooth:ImageVector by lazy { icon("Bluetooth","M17 7l-5-5h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5-5-4.3-4.29L17 7zm-4-1.17L14.88 7.7 13 9.58V5.83zm1.88 10.46L13 18.17v-3.76l1.88 1.88z") }
    val BluetoothOff:ImageVector by lazy { icon("BluetoothOff","M13 5.83l1.88 1.88-1.6 1.6 1.41 1.41 3.02-3.02L12 2h-1v5.03l2 2v-3.2zM5.41 4L4 5.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l4.29-4.29 2.3 2.29L20 18.59 5.41 4zM13 18.17v-3.76l1.88 1.88L13 18.17z") }
    val WifiOff:ImageVector by lazy { icon("WifiOff","M22.99 9C19.15 5.16 13.8 3.76 8.84 4.78l2.52 2.52c3.47-.17 6.99 1.05 9.63 3.7l2-2zm-4 4c-1.29-1.29-2.84-2.13-4.49-2.56l3.53 3.53.96-.97zM2 3.05L5.07 6.1C3.6 6.82 2.22 7.78 1 9l2 2c1.23-1.23 2.65-2.16 4.17-2.78l2.24 2.24C7.79 10.89 6.27 11.74 5 13l2 2c1.35-1.35 3.11-2.04 4.89-2.06l7.08 7.08 1.41-1.41L3.41 1.64 2 3.05zM9 17l3 3 3-3c-1.65-1.66-4.34-1.66-6 0z") }
    val EqualizerOff:ImageVector by lazy { icon("EqualizerOff","M2.81 2.81a.996.996 0 0 0-1.41 1.41L7 9.83V18h2v-6.17l2 2V22h2v-6.17l6.78 6.78a.996.996 0 1 0 1.41-1.41L2.81 2.81zM13 2h-2v6.17l2 2V2zm4 4h-2v6.17l2 2V6zm4 4h-2v4h2v-4zM5 10H3v4h2v-4z") }
    val Downloading:ImageVector by lazy { icon("Downloading","M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm1-12v4.17l1.59-1.59L16 12l-4 4-4-4 1.41-1.41L11 12.17V8h2z") }
    val HeadphonesOff:ImageVector by lazy { icon("HeadphonesOff","M2.81 2.81a.996.996 0 0 0-1.41 1.41l2.82 2.82A8.95 8.95 0 0 0 3 11.5V17c0 1.66 1.34 3 3 3h3v-7.17l10.78 10.78a.996.996 0 1 0 1.41-1.41L2.81 2.81zM12 3c-1.76 0-3.4.51-4.79 1.38l1.48 1.48A6.96 6.96 0 0 1 12 5c3.87 0 7 3.13 7 7v2h-3.17l5.04 5.04c.08-.34.13-.68.13-1.04v-6c0-4.97-4.03-9-9-9z") }
}
/** 0.50.0 Phase 2.2 (T4.2): the icon Windows' endpoint form factor and the device's name describe. */
internal fun OutputDeviceKind.outputIcon():ImageVector=when(this) {
    OutputDeviceKind.Speaker->RiffIcons.TwoToneSpeaker
    OutputDeviceKind.Headphones->RiffIcons.TwoToneHeadphones
    OutputDeviceKind.WirelessEarphones->RiffIcons.TwoToneWirelessEarphones
    OutputDeviceKind.WiredEarphones->RiffIcons.TwoToneWiredEarphones
    OutputDeviceKind.Laptop->RiffIcons.TwoToneLaptop
    OutputDeviceKind.Tv->RiffIcons.TwoToneTv
}
@Composable internal fun RiffIcon(icon:ImageVector,label:String?=null,tint:Color=RiffColors.white,modifier:Modifier=Modifier) {
    Image(rememberVectorPainter(icon),contentDescription=label,colorFilter=ColorFilter.tint(tint),modifier=modifier.size(RiffSpace.icon))
}
