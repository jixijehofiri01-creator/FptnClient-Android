package com.example.core.ui.flags

import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * Crisp, iconic, geometrically balanced Jolly Roger flag renderer:
 * - Clean matte charcoal-obsidian flag cloth with subtle radial depth (zero distracting grid noise).
 * - Symmetrical classic crossed bones with cleanly joined tapered shafts and double condyle ends.
 * - Bold, unmistakable heraldic skull with smooth rounded cranium, balanced cheekbones, symmetric
 *   oval orbital sockets, crisp inverted-heart nasal cavity, and cleanly articulated teeth.
 */
internal object PirateFlagRenderer {

    fun draw(canvas: AndroidCanvas, w: Float, h: Float) {
        val cx = w * 0.50f
        val cy = h * 0.50f
        val unit = minOf(w, h)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // 1. Deep matte charcoal-black flag cloth with gentle center-lit depth
        fill.shader = RadialGradient(
            cx,
            cy,
            maxOf(w, h) * 0.72f,
            intArrayOf(0xFF1A1D24.toInt(), 0xFF101218.toInt(), 0xFF07080B.toInt()),
            floatArrayOf(0f, 0.60f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null

        val boneIvory = 0xFFF5F3EC.toInt()
        val boneShade = 0xFFDBD6C8.toInt()
        val cutoutDark = 0xFF0E1015.toInt()

        // 2. Classic symmetrical crossed bones positioned behind and slightly below the skull
        drawCrossedBones(
            canvas = canvas,
            cx = cx,
            cy = cy + unit * 0.08f,
            unit = unit,
            ivory = boneIvory,
            shade = boneShade,
            outline = cutoutDark,
            fill = fill,
            stroke = stroke,
        )

        // 3. Clean dark halo behind the skull to separate it cleanly from the bone intersection
        fill.color = cutoutDark
        canvas.drawCircle(cx, cy - unit * 0.06f, unit * 0.255f, fill)

        // 4. Clean, iconic, perfectly symmetrical skull
        drawIconicSkull(
            canvas = canvas,
            cx = cx,
            cy = cy - unit * 0.07f,
            r = unit * 0.245f,
            ivory = boneIvory,
            cutout = cutoutDark,
            fill = fill,
            stroke = stroke,
        )
    }

    private fun drawCrossedBones(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        unit: Float,
        ivory: Int,
        shade: Int,
        outline: Int,
        fill: Paint,
        stroke: Paint,
    ) {
        val halfLen = unit * 0.385f
        val shaftHalfH = unit * 0.030f
        val knobR = unit * 0.044f
        val knobOffsetY = unit * 0.028f
        val angles = floatArrayOf(-27f, 27f)

        for ((idx, angle) in angles.withIndex()) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(angle)

            val shaft = AndroidPath().apply {
                moveTo(-halfLen, -shaftHalfH * 1.15f)
                quadTo(0f, -shaftHalfH * 0.72f, halfLen, -shaftHalfH * 1.15f)
                lineTo(halfLen, shaftHalfH * 1.15f)
                quadTo(0f, shaftHalfH * 0.72f, -halfLen, shaftHalfH * 1.15f)
                close()
            }

            // Crisp dark separation outline around the upper crossing bone
            if (idx == 1) {
                stroke.color = outline
                stroke.strokeWidth = (unit * 0.022f).coerceAtLeast(1.8f)
                canvas.drawPath(shaft, stroke)
            }

            fill.color = if (idx == 0) shade else ivory
            canvas.drawPath(shaft, fill)

            for (endSign in floatArrayOf(-1f, 1f)) {
                val ex = endSign * (halfLen + knobR * 0.14f)
                canvas.drawCircle(ex, -knobOffsetY, knobR, fill)
                canvas.drawCircle(ex, knobOffsetY, knobR, fill)
            }

            canvas.restore()
        }
    }

    private fun drawIconicSkull(
        canvas: AndroidCanvas,
        cx: Float,
        cy: Float,
        r: Float,
        ivory: Int,
        cutout: Int,
        fill: Paint,
        stroke: Paint,
    ) {
        // Upper smooth domed cranium + subtle rounded cheekbones + neat upper jaw
        val skullPath = AndroidPath().apply {
            // Start at left temple
            moveTo(cx - r * 0.86f, cy - r * 0.06f)
            // Left upper dome -> crown
            cubicTo(
                cx - r * 0.90f, cy - r * 0.72f,
                cx - r * 0.48f, cy - r * 1.00f,
                cx, cy - r * 1.00f,
            )
            // Crown -> right upper dome
            cubicTo(
                cx + r * 0.48f, cy - r * 1.00f,
                cx + r * 0.90f, cy - r * 0.72f,
                cx + r * 0.86f, cy - r * 0.06f,
            )
            // Right cheek curve -> right jaw inset
            cubicTo(
                cx + r * 0.86f, cy + r * 0.28f,
                cx + r * 0.66f, cy + r * 0.46f,
                cx + r * 0.48f, cy + r * 0.52f,
            )
            // Right jaw vertical taper -> lower right corner
            cubicTo(
                cx + r * 0.46f, cy + r * 0.78f,
                cx + r * 0.42f, cy + r * 0.94f,
                cx + r * 0.30f, cy + r * 0.96f,
            )
            // Clean slightly curved bottom dental edge
            quadTo(cx, cy + r * 1.01f, cx - r * 0.30f, cy + r * 0.96f)
            // Left jaw vertical taper -> left cheek
            cubicTo(
                cx - r * 0.42f, cy + r * 0.94f,
                cx - r * 0.46f, cy + r * 0.78f,
                cx - r * 0.48f, cy + r * 0.52f,
            )
            cubicTo(
                cx - r * 0.66f, cy + r * 0.46f,
                cx - r * 0.86f, cy + r * 0.28f,
                cx - r * 0.86f, cy - r * 0.06f,
            )
            close()
        }

        // Subtle ivory lighting across the cranium for clean polish at both hero and icon sizes
        fill.shader = RadialGradient(
            cx,
            cy - r * 0.34f,
            r * 1.45f,
            intArrayOf(0xFFFFFFFF.toInt(), ivory, 0xFFE3DEC8.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(skullPath, fill)
        fill.shader = null

        // Subtle dark outline to keep silhouette crisp against the crossed bones
        stroke.color = cutout
        stroke.strokeWidth = (r * 0.045f).coerceAtLeast(1.2f)
        canvas.drawPath(skullPath, stroke)

        // Symmetric bold slightly-angled oval eye sockets
        fill.color = cutout
        val eyeRx = r * 0.24f
        val eyeRy = r * 0.205f
        val eyeRect = RectF(-eyeRx, -eyeRy, eyeRx, eyeRy)
        for (side in floatArrayOf(-1f, 1f)) {
            canvas.save()
            canvas.translate(cx + side * r * 0.345f, cy - r * 0.02f)
            canvas.rotate(side * -8f)
            canvas.drawOval(eyeRect, fill)
            canvas.restore()
        }

        // Classic clean inverted-heart / teardrop nasal cavity
        val nose = AndroidPath().apply {
            moveTo(cx, cy + r * 0.14f)
            cubicTo(
                cx + r * 0.13f, cy + r * 0.26f,
                cx + r * 0.14f, cy + r * 0.44f,
                cx + r * 0.045f, cy + r * 0.46f,
            )
            lineTo(cx, cy + r * 0.39f)
            lineTo(cx - r * 0.045f, cy + r * 0.46f)
            cubicTo(
                cx - r * 0.14f, cy + r * 0.44f,
                cx - r * 0.13f, cy + r * 0.26f,
                cx, cy + r * 0.14f,
            )
            close()
        }
        canvas.drawPath(nose, fill)

        // Clean vertical teeth slits on lower jaw (4 evenly spaced teeth)
        stroke.color = cutout
        stroke.strokeWidth = (r * 0.068f).coerceAtLeast(1.4f)
        val toothSplits = floatArrayOf(-0.18f, 0.0f, 0.18f)
        for (tx in toothSplits) {
            canvas.drawLine(
                cx + r * tx,
                cy + r * 0.67f,
                cx + r * tx,
                cy + r * 0.99f,
                stroke,
            )
        }
    }
}
