package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom 24.dp Shiba Inu & cozy tavern vector icons for the primary bottom/rail navigation bar.
 * Built with SolidColor strokes/fills so Material 3 NavigationBarItem / NavigationRailItem
 * tinting (active/inactive LocalContentColor) works natively in both light and dark themes.
 */
object MaruNavIcons {

    val Campfire: ImageVector by lazy {
        ImageVector.Builder(
            name = "MaruNavCampfire",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val ink = SolidColor(Color.Black)
            // Warm dancing outer flame silhouette
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12.2f, 2.8f)
                curveTo(14.9f, 5.4f, 17.5f, 8.1f, 17.5f, 11.7f)
                curveTo(17.5f, 14.2f, 15.6f, 16.0f, 12.0f, 16.0f)
                curveTo(8.4f, 16.0f, 6.5f, 14.2f, 6.5f, 11.5f)
                curveTo(6.5f, 9.8f, 7.3f, 8.4f, 8.3f, 7.3f)
                curveTo(8.4f, 8.8f, 9.2f, 9.4f, 9.8f, 9.0f)
                curveTo(10.0f, 6.7f, 10.7f, 4.4f, 12.2f, 2.8f)
                close()
            }
            // Inner cozy hearth flame tongue
            path(
                fill = ink,
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12.1f, 9.2f)
                curveTo(13.4f, 10.6f, 14.2f, 11.7f, 14.2f, 13.0f)
                curveTo(14.2f, 14.2f, 13.2f, 15.0f, 12.0f, 15.0f)
                curveTo(10.8f, 15.0f, 9.8f, 14.2f, 9.8f, 13.0f)
                curveTo(9.8f, 11.7f, 10.7f, 10.4f, 12.1f, 9.2f)
                close()
            }
            // Crossed tavern hearth logs
            path(
                stroke = ink,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.2f, 20.6f)
                lineTo(19.6f, 17.0f)
                moveTo(4.4f, 17.0f)
                lineTo(19.8f, 20.6f)
            }
        }.build()
    }

    val Gold: ImageVector by lazy {
        ImageVector.Builder(
            name = "MaruNavGold",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val ink = SolidColor(Color.Black)
            // Minted tavern coin outer rim
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.99f, 3f)
                close()
            }
            // Three stamped Shiba paw toe beans
            // Left toe
            path(fill = ink) {
                moveTo(8.3f, 8.6f)
                arcTo(1.2f, 1.45f, 0f, isMoreThanHalf = true, isPositiveArc = true, 8.29f, 8.6f)
                close()
            }
            // Center top toe
            path(fill = ink) {
                moveTo(12.0f, 7.2f)
                arcTo(1.2f, 1.45f, 0f, isMoreThanHalf = true, isPositiveArc = true, 11.99f, 7.2f)
                close()
            }
            // Right toe
            path(fill = ink) {
                moveTo(15.7f, 8.6f)
                arcTo(1.2f, 1.45f, 0f, isMoreThanHalf = true, isPositiveArc = true, 15.69f, 8.6f)
                close()
            }
            // Central minted Shiba paw pad
            path(
                fill = ink,
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12.0f, 11.3f)
                curveTo(13.8f, 11.3f, 15.2f, 12.9f, 15.2f, 14.6f)
                curveTo(15.2f, 15.8f, 14.3f, 16.6f, 13.2f, 16.6f)
                curveTo(12.7f, 16.6f, 12.3f, 16.3f, 12.0f, 16.3f)
                curveTo(11.7f, 16.3f, 11.3f, 16.6f, 10.8f, 16.6f)
                curveTo(9.7f, 16.6f, 8.8f, 15.8f, 8.8f, 14.6f)
                curveTo(8.8f, 12.9f, 10.2f, 11.3f, 12.0f, 11.3f)
                close()
            }
        }.build()
    }

    val Gear: ImageVector by lazy {
        ImageVector.Builder(
            name = "MaruNavGear",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val ink = SolidColor(Color.Black)
            // Ornate Shiba-eared adventurer helm silhouette
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.6f, 9.6f)
                lineTo(4.9f, 3.6f)
                lineTo(9.5f, 6.8f)
                curveTo(11.1f, 6.2f, 12.9f, 6.2f, 14.5f, 6.8f)
                lineTo(19.1f, 3.6f)
                lineTo(18.4f, 9.6f)
                curveTo(18.8f, 12.8f, 17.4f, 16.6f, 15.0f, 18.8f)
                lineTo(12.0f, 21.0f)
                lineTo(9.0f, 18.8f)
                curveTo(6.6f, 16.6f, 5.2f, 12.8f, 5.6f, 9.6f)
                close()
            }
            // Helm brow-guard & nasal crest
            path(
                stroke = ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.4f, 11.2f)
                lineTo(12.0f, 12.8f)
                lineTo(16.6f, 11.2f)
                moveTo(12.0f, 6.7f)
                lineTo(12.0f, 17.0f)
            }
        }.build()
    }

    val Guild: ImageVector by lazy {
        ImageVector.Builder(
            name = "MaruNavGuild",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val ink = SolidColor(Color.Black)
            // Twin Shiba-eared warband shield / banner crest
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.2f, 7.6f)
                lineTo(6.2f, 3.4f)
                lineTo(9.7f, 6.2f)
                lineTo(14.3f, 6.2f)
                lineTo(17.8f, 3.4f)
                lineTo(18.8f, 7.6f)
                curveTo(18.8f, 13.4f, 16.4f, 17.8f, 12.0f, 20.8f)
                curveTo(7.6f, 17.8f, 5.2f, 13.4f, 5.2f, 7.6f)
                close()
            }
            // Warband chevron emblem inside the crest
            path(
                stroke = ink,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.9f, 11.8f)
                lineTo(12.0f, 9.4f)
                lineTo(15.1f, 11.8f)
                moveTo(9.6f, 15.2f)
                lineTo(12.0f, 13.2f)
                lineTo(14.4f, 15.2f)
            }
        }.build()
    }

    val AskMaru: ImageVector by lazy {
        ImageVector.Builder(
            name = "MaruNavAskMaru",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            val ink = SolidColor(Color.Black)
            // Warm rounded Shiba-eared tavern speech lantern
            path(
                stroke = ink,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.6f, 8.8f)
                lineTo(6.3f, 4.1f)
                lineTo(9.9f, 6.9f)
                lineTo(14.1f, 6.9f)
                lineTo(17.7f, 4.1f)
                lineTo(18.4f, 8.8f)
                curveTo(19.6f, 10.1f, 20.1f, 11.7f, 19.7f, 13.4f)
                curveTo(19.2f, 15.8f, 17.0f, 17.6f, 14.3f, 17.6f)
                lineTo(10.0f, 17.6f)
                lineTo(6.3f, 20.3f)
                lineTo(6.9f, 16.9f)
                curveTo(5.0f, 15.7f, 4.1f, 13.8f, 4.3f, 11.7f)
                curveTo(4.4f, 10.5f, 4.9f, 9.6f, 5.6f, 8.8f)
                close()
            }
            // Small hearth-spark dot triad inside speech bubble
            path(fill = ink) {
                moveTo(9.4f, 12.2f)
                arcTo(1.0f, 1.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 9.39f, 12.2f)
                close()
            }
            path(fill = ink) {
                moveTo(12.1f, 12.2f)
                arcTo(1.0f, 1.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 12.09f, 12.2f)
                close()
            }
            path(fill = ink) {
                moveTo(14.8f, 12.2f)
                arcTo(1.0f, 1.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 14.79f, 12.2f)
                close()
            }
        }.build()
    }
}

