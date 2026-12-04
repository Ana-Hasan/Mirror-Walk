package com.mirrorwalk.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import androidx.compose.ui.graphics.toArgb
import com.mirrorwalk.ui.theme.LightBackground
import com.mirrorwalk.ui.theme.LightGreenText
import com.mirrorwalk.ui.theme.LightMutedText
import com.mirrorwalk.ui.theme.LightSurface
import com.mirrorwalk.ui.theme.NeonGreen
import kotlin.math.cos
import kotlin.math.ceil
import kotlin.math.min

object RouteThumbnailGenerator {
    private const val SIZE = 512
    private const val PAD = 54f
    private val COLOR_DARK_GREEN = LightGreenText.toArgb()
    private val COLOR_NEON = NeonGreen.toArgb()
    private val COLOR_PAPER = LightSurface.toArgb()
    private val COLOR_CREAM = LightBackground.toArgb()
    private val COLOR_MUTED = LightMutedText.toArgb()
    private const val MAX_THUMBNAIL_POINTS = 2_000

    fun render(points: List<RecordedPoint>, distanceMeters: Double): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_CREAM)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_PAPER }
        canvas.drawRoundRect(RectF(14f, 14f, SIZE - 14f, SIZE - 14f), 34f, 34f, cardPaint)

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_GREEN
            textSize = 23f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        canvas.drawText("MIRRORWALK  ·  ROUTE", PAD, 55f, headerPaint)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_GREEN
            alpha = 18
            strokeWidth = 1.5f
        }
        for (index in 0..5) {
            val position = PAD + index * 80f
            canvas.drawLine(position, 78f, position, 390f, gridPaint)
            canvas.drawLine(PAD, 78f + index * 62f, SIZE - PAD, 78f + index * 62f, gridPaint)
        }

        if (points.size >= 2) drawRoute(canvas, points)

        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_GREEN
            textSize = 40f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val distanceKm = distanceMeters / 1000.0
        canvas.drawText(String.format(java.util.Locale.US, "%.2f km", distanceKm), PAD, 458f, valuePaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        canvas.drawText("S  START", SIZE - 186f, 436f, footerPaint)
        canvas.drawText("F  FINISH", SIZE - 186f, 464f, footerPaint)
        return bitmap
    }

    fun encodeJpeg(bitmap: Bitmap): String {
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun drawRoute(canvas: Canvas, points: List<RecordedPoint>) {
        val middleLatitude = points.asSequence().map { it.latitude }.average()
        val longitudeScale = cos(Math.toRadians(middleLatitude)).coerceAtLeast(0.1)
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY
        points.forEach { point ->
            val x = point.longitude * longitudeScale
            minX = min(minX, x)
            maxX = maxOf(maxX, x)
            minY = min(minY, point.latitude)
            maxY = maxOf(maxY, point.latitude)
        }
        val rangeX = (maxX - minX).coerceAtLeast(0.000001)
        val rangeY = (maxY - minY).coerceAtLeast(0.000001)
        val routeArea = RectF(PAD, 82f, SIZE - PAD, 378f)
        val scale = min(routeArea.width() / rangeX, routeArea.height() / rangeY).toFloat()
        val drawnWidth = (rangeX * scale).toFloat()
        val drawnHeight = (rangeY * scale).toFloat()
        val left = routeArea.centerX() - drawnWidth / 2f
        val top = routeArea.centerY() - drawnHeight / 2f
        val routePath = Path()
        val sampleEvery = ceil(points.size.toDouble() / MAX_THUMBNAIL_POINTS).toInt().coerceAtLeast(1)
        var startPoint: Pair<Float, Float>? = null
        var finishPoint: Pair<Float, Float>? = null
        points.forEachIndexed { index, point ->
            if (index == 0 || index == points.lastIndex || index % sampleEvery == 0) {
                val projectedX = point.longitude * longitudeScale
                val x = left + ((projectedX - minX) * scale).toFloat()
                val y = top + ((maxY - point.latitude) * scale).toFloat()
                if (index == 0) {
                    startPoint = Pair(x, y)
                    routePath.moveTo(x, y)
                } else {
                    routePath.lineTo(x, y)
                }
                if (index == points.lastIndex) finishPoint = Pair(x, y)
            }
        }

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_GREEN
            alpha = 32
            style = Paint.Style.STROKE
            strokeWidth = 19f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(routePath, shadowPaint)
        val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_DARK_GREEN
            style = Paint.Style.STROKE
            strokeWidth = 11f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(routePath, routePaint)

        val start = startPoint ?: return
        val finish = finishPoint ?: return
        val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        markerPaint.color = COLOR_DARK_GREEN
        canvas.drawCircle(start.first, start.second, 15f, markerPaint)
        markerPaint.color = COLOR_NEON
        canvas.drawCircle(finish.first, finish.second, 15f, markerPaint)
        markerPaint.color = COLOR_DARK_GREEN
        markerPaint.style = Paint.Style.STROKE
        markerPaint.strokeWidth = 4f
        canvas.drawCircle(start.first, start.second, 15f, markerPaint)
        canvas.drawCircle(finish.first, finish.second, 15f, markerPaint)
    }

}
