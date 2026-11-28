package dev.anish.watchcontroller.ui

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import dev.anish.watchcontroller.hid.HidLink
import dev.anish.watchcontroller.hid.LinkState

/** Which screen the app was last on, so the tile (and a cold launch) can go straight back. */
object LastMode {
    const val MEDIA = "media"
    const val POINTER = "pointer"
    private const val PREFS = "ui"
    private const val KEY = "last_mode"

    fun get(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, MEDIA) ?: MEDIA

    fun set(ctx: Context, mode: String) {
        if (mode == get(ctx)) return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode).apply()
        ControllerTile.requestRefresh(ctx)
    }
}

/**
 * Watch-face tile: connection status and two chips, Media and Pointer. The mode used last is
 * the filled chip and also what tapping the status opens, so one tap from the watch face lands
 * where you left off.
 */
class ControllerTile : TileService() {
    companion object {
        private const val RESOURCES_VERSION = "1"

        // Application context: the updater binds to SysUI, and binding from a service that is
        // being destroyed leaked the connection (seen when the link auto-stopped).
        fun requestRefresh(ctx: Context) {
            runCatching { getUpdater(ctx.applicationContext).requestUpdate(ControllerTile::class.java) }
        }
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(
                TileBuilders.Tile.Builder()
                    .setResourcesVersion(RESOURCES_VERSION)
                    .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(requestParams)))
                    .build()
            )
            "ControllerTile"
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())
            "ControllerTileResources"
        }

    private fun layout(req: RequestBuilders.TileRequest): LayoutElementBuilders.LayoutElement {
        val device = req.deviceConfiguration
        val last = LastMode.get(this)
        val status = when (val s = HidLink.state.value) {
            is LinkState.Connected -> s.host.name
            is LinkState.Connecting -> "Connecting…"
            else -> "Tap to connect"
        }

        val title = Text.Builder(this, "Watch Controller")
            .setTypography(Typography.TYPOGRAPHY_CAPTION1)
            .setColor(argb(Colors.DEFAULT.onSurface))
            .build()
        val statusText = Text.Builder(this, status)
            .setTypography(Typography.TYPOGRAPHY_BODY2)
            .setColor(argb(Colors.DEFAULT.primary))
            .setMaxLines(1)
            .setOverflow(TEXT_OVERFLOW_ELLIPSIZE_END)
            .setMultilineAlignment(TEXT_ALIGN_CENTER)
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(launch(last, "open")).build())
            .build()

        fun chip(mode: String, label: String) = CompactChip.Builder(this, label, launch(mode, mode), device)
            .setChipColors(
                if (mode == last) ChipColors.primaryChipColors(Colors.DEFAULT)
                else ChipColors.secondaryChipColors(Colors.DEFAULT)
            )
            .build()

        val chips = LayoutElementBuilders.Row.Builder()
            .addContent(chip(LastMode.MEDIA, "Media"))
            .addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(8f)).build())
            .addContent(chip(LastMode.POINTER, "Pointer"))
            .build()

        val column = LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .addContent(title)
            .addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(4f)).build())
            .addContent(statusText)
            .build()

        return PrimaryLayout.Builder(device)
            .setContent(column)
            .setPrimaryChipContent(chips)
            .build()
    }

    private fun launch(mode: String, id: String) = ModifiersBuilders.Clickable.Builder()
        .setId(id)
        .setOnClick(
            ActionBuilders.LaunchAction.Builder()
                .setAndroidActivity(
                    ActionBuilders.AndroidActivity.Builder()
                        .setPackageName(packageName)
                        .setClassName(MainActivity::class.java.name)
                        .addKeyToExtraMapping(
                            MainActivity.EXTRA_MODE,
                            ActionBuilders.AndroidStringExtra.Builder().setValue(mode).build(),
                        )
                        .build()
                )
                .build()
        )
        .build()
}
