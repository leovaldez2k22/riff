package com.musicglass.personal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.ceil

/** Popup windows sample the app layer underneath them; their own text stays sharp. */
internal class FrostedBackdrop(val layer:GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    var readers by mutableIntStateOf(0)
    /** Active video SurfaceViews underneath: never record a SurfaceView into an offscreen GraphicsLayer (breaks hole-punch). */
    var surfaceViews by mutableIntStateOf(0)
    /** The app's window, whose frames the popups follow (phone checks 29 Oct, bug 11). */
    var view:android.view.View?=null
}
internal val LocalFrostedBackdrop = staticCompositionLocalOf<FrostedBackdrop?> {null}
internal val LocalFrostedIntensity = compositionLocalOf {1f}

internal fun Modifier.frostedBackdropSource(backdrop:FrostedBackdrop):Modifier =
    onGloballyPositioned {backdrop.origin=it.positionOnScreen()}.drawWithContent {
        if(backdrop.readers>0 && backdrop.surfaceViews==0) {
            backdrop.layer.record {this@drawWithContent.drawContent()}
            drawLayer(backdrop.layer)
        } else drawContent()
    }

/** Feature 2: [cornerRadius] is the popup's own corner, for the Menu lens's rim. */
@Composable internal fun Modifier.frostedPopupBackground(cornerRadius:Dp=RiffGlassPopup.corner):Modifier {
    val backdrop=LocalFrostedBackdrop.current
    val intensity=LocalFrostedIntensity.current
    val density=LocalDensity.current.density
    val blurred=rememberGraphicsLayer()
    var origin by remember {mutableStateOf(Offset.Zero)}
    val style=LocalGlassStyle.current
    val spec=remember(style) {glassSpec(GlassRole.Menu,style)}
    val piece=remember {GlassPiece()}
    // A popup is a window of its own: it draws only when it changes, not when the app under it does, so its glass kept
    // the page it opened over (phone checks 29 Oct, bug 11; the owner again on 31 Oct, the Lyrics timing dialog). Each
    // frame of the app's window moves [appFrame], which the drawing below reads, so the popup draws again with the page
    // as it is. The listener is on the app's window whatever LocalView says: inside a dialog LocalView is the app's own
    // view, so the earlier "same window, nothing to follow" check left every dialog without it (found on the phone).
    // Only the popup's window draws again; with nothing changing beneath, nothing does.
    val activeBackdrop = backdrop?.takeIf { it.surfaceViews == 0 }
    var appFrame by remember {mutableIntStateOf(0)}
    DisposableEffect(activeBackdrop) {
        activeBackdrop?.let {it.readers++}
        val app=activeBackdrop?.view
        val refresh=android.view.ViewTreeObserver.OnPreDrawListener {appFrame++; true}
        app?.viewTreeObserver?.addOnPreDrawListener(refresh)
        onDispose {
            activeBackdrop?.let {it.readers--}
            app?.viewTreeObserver?.takeIf {it.isAlive}?.removeOnPreDrawListener(refresh)
        }
    }
    // Phase 8.2: every pop-out is Kyant glass over the app beneath, lined up by screen positions (RiffKyantPopup.kt).
    // Solid controls and a pop-out with nothing to read (or over a live SurfaceView) keep the opaque drawing below.
    if(activeBackdrop!=null && intensity>=0f && style.quality!=GlassQuality.Solid) {
        val screen=remember(activeBackdrop) {ScreenBackdrop(activeBackdrop) {appFrame}}
        return kyantPopupGlass(screen,cornerRadius,intensity,style)
    }
    return onGloballyPositioned {origin=it.positionOnScreen()}.drawWithContent {
        appFrame // read so that the app's next frame draws this again
        if(intensity<0f) { drawRect(Color.Black); menuRim(cornerRadius) } else {
            // Android 11 cannot blur (RenderEffect is API 31): it draws the opaque tint, never the page unblurred.
            if(activeBackdrop!=null && android.os.Build.VERSION.SDK_INT>=31) {
                // The owner's frosted-glass blur, bent at the rim by the Menu lens.
                val blur=RiffMenu.blur.value*density*intensity.coerceAtLeast(0f)
                val reach=glassReach(blur)
                val radius=cornerRadius.toPx().coerceAtMost(size.minDimension/2f)
                blurred.renderEffect=glassEffect(piece,spec,blur,reach,size.width,size.height,radius,density,1f)
                val area=IntSize(ceil(size.width+2*reach).toInt(),ceil(size.height+2*reach).toInt())
                val at=androidx.compose.ui.unit.Density(density,fontScale)
                val offset=activeBackdrop.origin-origin
                blurred.record(at,androidx.compose.ui.unit.LayoutDirection.Ltr,area) {translate(offset.x+reach,offset.y+reach) {drawLayer(activeBackdrop.layer)}}
                translate(-reach,-reach) {drawLayer(blurred)}
            } else drawRect(RiffMenu.tint.copy(alpha=.94f)) // Q18-046: nothing to blur, so the words beneath would show through.
            // A translucent tint keeps controls readable over bright covers, including at zero blur. Black, with a
            // rim that parts it from a black page (owner, 24 December).
            drawRect(RiffMenu.tint.copy(alpha=RiffMenu.tintAlpha))
            drawRect(Brush.linearGradient(listOf(White.copy(alpha=.04f+.08f*intensity.coerceIn(0f,1.5f)),Color.Transparent)))
            menuRim(cornerRadius)
        }
        drawContent()
    }
}

/** The thin edge of light around a pop-out, without which a black one would be lost on a black page. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.menuRim(cornerRadius: Dp) {
    val rim=RiffMenu.rimWidth.toPx()
    val corner=(cornerRadius.toPx()-rim/2).coerceAtLeast(0f)
    drawRoundRect(RiffMenu.rim,Offset(rim/2,rim/2),androidx.compose.ui.geometry.Size(size.width-rim,size.height-rim),CornerRadius(corner),style=Stroke(rim))
}

/**
 * A sheet or dialog is a window of its own and would bring back a status bar that the page has put away, and push the
 * page down with it. Asked outside the new window; [KeepStatusBarAway] goes inside it.
 * In Android's light mode that window would also lay a bright bar behind the navigation buttons, under a black sheet.
 */
@Composable internal fun statusBarAway():Boolean { val view=LocalView.current; return remember(view) {ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.statusBars())==false} }
@Composable internal fun KeepStatusBarAway(away:Boolean) { val view=LocalView.current
    SideEffect {(view.parent as? DialogWindowProvider)?.window?.let {it.isNavigationBarContrastEnforced=false
        WindowCompat.getInsetsController(it,it.decorView).run {isAppearanceLightNavigationBars=false; if(away) {systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsetsCompat.Type.statusBars())}}}} }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable internal fun FrostedAlertDialog(onDismissRequest:()->Unit,title:@Composable ()->Unit,
    text:@Composable ()->Unit,confirmButton:@Composable ()->Unit,dismissButton:(@Composable ()->Unit)?=null,
    modifier:Modifier=Modifier) {
    // The pop-out look (RiffMenu): the menus' panel and type, so a dialog and a menu read as one family.
    // Record the frosted dialog surface into a local backdrop so glass controls inside (BentoTile, GlassSegmented)
    // refract the dialog's immediate background instead of leaking the main window's Home backdrop.
    val dialogBackdrop=rememberRiffBackdrop()
    val shape=RoundedCornerShape(RiffMenu.corner); val away=statusBarAway()
    BasicAlertDialog(onDismissRequest=onDismissRequest,
        // A dialog is a window of its own, outside RiffApp's semantics, so its tags are named here for UI Automator
        // (the benchmarks' clean start could not find the restore offer's Not now, 31 Oct).
        modifier=modifier.semantics {testTagsAsResourceId=true}) {
        KeepStatusBarAway(away)
        Box(Modifier.widthIn(min=RiffDialog.minWidth,max=RiffDialog.maxWidth).clip(shape)) {
            Box(Modifier.matchParentSize().riffBackdropSource(dialogBackdrop).frostedPopupBackground(RiffMenu.corner))
            CompositionLocalProvider(LocalRiffBackdrop provides dialogBackdrop,LocalPageBackdrop provides dialogBackdrop) {
                Column(Modifier.padding(RiffDialog.padding)) {
                    CompositionLocalProvider(LocalContentColor provides White) {
                        ProvideTextStyle(RiffMenu.title.here()) {
                            Box(Modifier.padding(bottom=RiffDialog.titleBottom)) {title()}
                        }
                    }
                    CompositionLocalProvider(LocalContentColor provides White.copy(alpha=.85f)) {
                        ProvideTextStyle(RiffDialog.bodyText.here(RiffDialog.bodyKept)) {
                            Box(Modifier.weight(1f,fill=false).padding(bottom=RiffDialog.textBottom)) {text()}
                        }
                    }
                    Box(Modifier.align(androidx.compose.ui.Alignment.End)) {
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffDialog.buttonGap),
                            verticalArrangement=Arrangement.spacedBy(RiffDialog.buttonRowGap)) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}

/**
 * A notice at the top of the screen ("Liked on YouTube Music"): one panel of Menu glass with its words and action on
 * it, and a dark tint in the same shape so it stays readable over a bright cover (phone checks 29 Oct, bug 10).
 * [backdrop] is the immediate layer underneath the notice (the active player, lyrics, or shell scene).
 */
@Composable internal fun GlassNotice(data:SnackbarData,backdrop:RiffBackdrop?=LocalRiffBackdrop.current,accent:Color=Pink) {
    val shape=RoundedCornerShape(RiffRadius.card)
    // Drawn after the overlay backdrop closes, so it bends whatever screen or player sits directly beneath it.
    Row(Modifier.padding(horizontal=RiffSpace.block).fillMaxWidth().riffGlass(GlassRole.Menu,RiffRadius.card,backdrop=backdrop,kyant=true)
        .clip(shape).background(Color.Black.copy(alpha=.35f)).heightIn(min=RiffSpace.touch).padding(start=RiffSpace.block,end=RiffSpace.tight),
        verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
        Text(data.visuals.message,color=White,style=RiffText.body.here(),modifier=Modifier.weight(1f).padding(vertical=RiffSpace.rowGap))
        data.visuals.actionLabel?.let {label->
            TextButton({data.performAction()}) {Text(label,color=accent,style=RiffText.body.here())}
        } ?: Spacer(Modifier.width(RiffSpace.rowGap))
    }
}

/**
 * A bottom sheet in the pop-outs' frosted glass (owner, 10 November 2026: no grey sheets). The sheet's own surface is
 * clear; the glass is drawn by [frostedPopupBackground], which reads the app beneath as every pop-out does, and runs
 * under the navigation bar.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** [full]: open at its whole height at once, for a sheet whose buttons stand at its end. */
@Composable internal fun GlassSheet(onDismissRequest:()->Unit, full:Boolean=false, tint:Color=Color.Transparent, content:@Composable androidx.compose.foundation.layout.ColumnScope.()->Unit) {
    val corner=RiffGlassPopup.corner
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(topStart=corner,topEnd=corner)
    val sheetBackdrop=rememberRiffBackdrop(); val away=statusBarAway()
    androidx.compose.material3.ModalBottomSheet(onDismissRequest=onDismissRequest,sheetState=androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded=full),containerColor=Color.Transparent,
        scrimColor=Color.Black.copy(alpha=.55f),shape=shape,dragHandle=null,
        contentWindowInsets={androidx.compose.foundation.layout.WindowInsets(0)}) {
        KeepStatusBarAway(away)
        Box(Modifier.fillMaxWidth().clip(shape)) {
            Box(Modifier.matchParentSize().riffBackdropSource(sheetBackdrop).frostedPopupBackground(corner).background(tint))
            CompositionLocalProvider(LocalRiffBackdrop provides sheetBackdrop,LocalPageBackdrop provides sheetBackdrop) {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
                    androidx.compose.foundation.layout.Box(Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally).padding(vertical=RiffSpace.rowGap)
                        .size(RiffSheet.handle).clip(androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.pill)).background(White.copy(alpha=.4f)))
                    content()
                }
            }
        }
    }
}
