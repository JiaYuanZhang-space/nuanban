package com.nuanban.app.rtc

private fun clamp01(v: Double): Double = if (v < 0.0) 0.0 else if (v > 1.0) 1.0 else v

fun denormX(x: Double, widthPx: Int): Float = (clamp01(x) * widthPx).toFloat()
fun denormY(y: Double, heightPx: Int): Float = (clamp01(y) * heightPx).toFloat()

fun normX(px: Float, widthPx: Int): Double = if (widthPx == 0) 0.0 else (px / widthPx).toDouble()
fun normY(px: Float, heightPx: Int): Double = if (heightPx == 0) 0.0 else (px / heightPx).toDouble()
