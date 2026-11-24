package com.riz.player

import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewOutlineProvider

fun glass(radius: Float): Drawable {
    val shadowBase = GradientDrawable().apply {
        cornerRadius = radius
        setColor(0x33050914)
    }
    val liquidBody = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            0x4DFFFFFF,
            0x18FFFFFF,
            0x0DFFFFFF,
            0x24FFFFFF
        )
    ).apply {
        cornerRadius = radius
    }
    val rimStroke = GradientDrawable().apply {
        cornerRadius = radius
        setStroke(3, 0x66FFFFFF)
        setColor(Color.TRANSPARENT)
    }
    return LayerDrawable(arrayOf(shadowBase, liquidBody, rimStroke)).apply {
        setLayerInset(0, 0, 4, 0, 0)
    }
}

fun glassBadge(radius: Float): Drawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(0x991A1E29.toInt(), 0xCC0D111A.toInt())
    ).apply {
        cornerRadius = radius
        setStroke(2, 0x55FFFFFF)
    }

fun View.apply3DGlass(radius: Float = 40f, elev: Float = 14f) {
    background = glass(radius)
    elevation = elev
    outlineProvider = ViewOutlineProvider.BACKGROUND
    outlineAmbientShadowColor = 0x66000000.toInt()
    outlineSpotShadowColor = 0x99000000.toInt()
}

fun appBackground() =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            0xFF1F0B38.toInt(),
            0xFF0A192F.toInt(),
            0xFF0D324D.toInt(),
            0xFF1B0C2E.toInt()
        )
    )
