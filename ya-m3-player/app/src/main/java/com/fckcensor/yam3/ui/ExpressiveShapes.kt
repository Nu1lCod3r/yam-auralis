package com.fckcensor.yam3.ui

import androidx.compose.foundation.shape.GenericShape
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

fun ScallopedShape(lobes: Int = 10, depth: Float = 0.085f) = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val baseR = minOf(cx, cy) * (1f - depth)
    val amp = minOf(cx, cy) * depth
    val steps = lobes * 24
    for (i in 0..steps) {
        val angle = 2.0 * Math.PI * i / steps
        val r = baseR + amp * cos(lobes * angle).toFloat()
        val x = cx + r * cos(angle).toFloat()
        val y = cy + r * sin(angle).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

fun CloverShape() = ScallopedShape(lobes = 4, depth = 0.11f)

fun BurstShape() = ScallopedShape(lobes = 8, depth = 0.10f)

fun SoftHexShape() = ScallopedShape(lobes = 6, depth = 0.055f)

fun SquircleShape(power: Double = 3.2) = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val rx = cx
    val ry = cy
    val exp = 2.0 / power
    val steps = 96
    for (i in 0..steps) {
        val t = 2.0 * Math.PI * i / steps
        val ct = cos(t)
        val st = sin(t)
        val x = cx + (rx * sign(ct) * abs(ct).pow(exp)).toFloat()
        val y = cy + (ry * sign(st) * abs(st).pow(exp)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
