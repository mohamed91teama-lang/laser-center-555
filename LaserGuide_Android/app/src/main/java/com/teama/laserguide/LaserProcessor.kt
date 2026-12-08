package com.teama.laserguide

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

data class LaserParams(
    val sMin: Int = 170,
    val minArea: Int = 20,
    val aspectMin: Double = 0.45,
    val filterShape: Boolean = true,
    val roiRadius: Int = 330,
    val centerTol: Int = 5
)

data class ProcessResult(
    val mainBitmap: Bitmap,
    val maskBitmap: Bitmap,
    val detected: Boolean,
    val dx: Double = 0.0,
    val dy: Double = 0.0,
    val dist: Double = 0.0,
    val area: Double = 0.0,
    val nTotal: Int = 0,
    val nArea: Int = 0,
    val nShape: Int = 0
)

class LaserProcessor {

    companion object {
        const val W = 960
        const val H = 720
        private const val RED_LO_1 = 0.0
        private const val RED_HI_1 = 12.0
        private const val RED_LO_2 = 168.0
        private const val RED_HI_2 = 180.0
        private const val V_MIN = 80.0
    }

    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
    private val yuvMat = Mat()
    private val bgrFull = Mat()
    private val frame = Mat()
    private val hsv = Mat()
    private val m1 = Mat()
    private val m2 = Mat()
    private val mask = Mat()
    private val roi = Mat()
    private val maskSmall = Mat()
    private val maskRgba = Mat()
    private val frameRgba = Mat()
    private val overlay = Mat()

    fun processNv21(nv21: ByteArray, srcWidth: Int, srcHeight: Int, params: LaserParams): ProcessResult {
        if (yuvMat.rows() != srcHeight + srcHeight / 2 || yuvMat.cols() != srcWidth) {
            yuvMat.create(srcHeight + srcHeight / 2, srcWidth, CvType.CV_8UC1)
        }
        yuvMat.put(0, 0, nv21)
        Imgproc.cvtColor(yuvMat, bgrFull, Imgproc.COLOR_YUV2BGR_NV21)
        Imgproc.resize(bgrFull, frame, Size(W.toDouble(), H.toDouble()))

        val cx = W / 2
        val cy = H / 2
        val tol = params.centerTol
        val roiR = params.roiRadius

        Imgproc.cvtColor(frame, hsv, Imgproc.COLOR_BGR2HSV)

        Core.inRange(hsv, Scalar(RED_LO_1, params.sMin.toDouble(), V_MIN), Scalar(RED_HI_1, 255.0, 255.0), m1)
        Core.inRange(hsv, Scalar(RED_LO_2, params.sMin.toDouble(), V_MIN), Scalar(RED_HI_2, 255.0, 255.0), m2)
        Core.bitwise_or(m1, m2, mask)
        Imgproc.GaussianBlur(mask, mask, Size(5.0, 5.0), 0.0)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)

        if (roi.rows() != mask.rows() || roi.cols() != mask.cols()) {
            roi.create(mask.size(), CvType.CV_8UC1)
        }
        roi.setTo(Scalar(0.0))
        Imgproc.circle(roi, Point(cx.toDouble(), cy.toDouble()), roiR, Scalar(255.0), -1)
        Core.bitwise_and(mask, roi, mask)

        // Draw ROI, deadband, center crosshair
        Imgproc.circle(frame, Point(cx.toDouble(), cy.toDouble()), roiR, Scalar(180.0, 180.0, 60.0), 1, Imgproc.LINE_AA)
        Imgproc.circle(frame, Point(cx.toDouble(), cy.toDouble()), tol, Scalar(255.0, 255.0, 0.0), 2, Imgproc.LINE_AA)
        Imgproc.drawMarker(frame, Point(cx.toDouble(), cy.toDouble()), Scalar(255.0, 255.0, 0.0), Imgproc.MARKER_CROSS, 15, 1)

        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        val maskCopy = mask.clone()
        Imgproc.findContours(maskCopy, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        maskCopy.release()
        hierarchy.release()

        var best: MatOfPoint? = null
        var bestArea = 0.0
        var nArea = 0
        var nShape = 0

        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < params.minArea) continue
            nArea++
            if (params.filterShape) {
                val rect = Imgproc.boundingRect(c)
                if (rect.width == 0 || rect.height == 0) continue
                val ratio = min(rect.width, rect.height).toDouble() / max(rect.width, rect.height).toDouble()
                if (ratio < params.aspectMin) {
                    nShape++
                    continue
                }
            }
            if (area > bestArea) {
                bestArea = area
                best = c
            }
        }

        var detected = false
        var dx = 0.0
        var dy = 0.0
        var dist = 0.0

        if (best != null) {
            val moments = Imgproc.moments(best)
            if (moments.m00 != 0.0) {
                detected = true
                val bx = moments.m10 / moments.m00
                val by = moments.m01 / moments.m00
                dx = bx - cx
                dy = by - cy
                dist = hypot(dx, dy)
                val centered = dist <= tol

                val (leftAct, rightAct) = getScrewActions(dx, dy, tol.toDouble())
                val color = if (centered) Scalar(0.0, 220.0, 0.0) else Scalar(0.0, 60.0, 255.0)

                Imgproc.drawContours(frame, listOf(best), -1, color, 1)
                val bi = Point(bx.roundToInt().toDouble(), by.roundToInt().toDouble())
                Imgproc.circle(frame, bi, 12, color, 2, Imgproc.LINE_AA)
                Imgproc.circle(frame, bi, 3, color, -1)

                if (!centered) {
                    Imgproc.arrowedLine(
                        frame, bi, Point(cx.toDouble(), cy.toDouble()),
                        Scalar(0.0, 200.0, 255.0), 2, Imgproc.LINE_AA, 0, 0.20
                    )
                }

                val hudW = 480
                val hudH = 100
                val hudX = (W - hudW) / 2
                val hudY = H - hudH - 10

                frame.copyTo(overlay)
                Imgproc.rectangle(
                    overlay,
                    Point(hudX.toDouble(), hudY.toDouble()),
                    Point((hudX + hudW).toDouble(), (hudY + hudH).toDouble()),
                    Scalar(20.0, 20.0, 20.0), -1
                )
                Core.addWeighted(overlay, 0.88, frame, 0.12, 0.0, frame)
                Imgproc.rectangle(
                    frame,
                    Point(hudX.toDouble(), hudY.toDouble()),
                    Point((hudX + hudW).toDouble(), (hudY + hudH).toDouble()),
                    Scalar(120.0, 120.0, 120.0), 1
                )

                if (centered) {
                    Imgproc.putText(
                        frame, "CENTERED", Point((hudX + 130).toDouble(), (hudY + 65).toDouble()),
                        Imgproc.FONT_HERSHEY_SIMPLEX, 1.4, Scalar(0.0, 220.0, 0.0), 3, Imgproc.LINE_AA
                    )
                    Imgproc.putText(
                        frame, "OK", Point((hudX + 380).toDouble(), (hudY + 65).toDouble()),
                        Imgproc.FONT_HERSHEY_SIMPLEX, 1.0, Scalar(0.0, 220.0, 0.0), 2, Imgproc.LINE_AA
                    )
                } else {
                    Imgproc.line(
                        frame,
                        Point((hudX + hudW / 2).toDouble(), (hudY + 10).toDouble()),
                        Point((hudX + hudW / 2).toDouble(), (hudY + hudH - 10).toDouble()),
                        Scalar(80.0, 80.0, 80.0), 1
                    )

                    Imgproc.putText(
                        frame, "LEFT SCREW", Point((hudX + 20).toDouble(), (hudY + 30).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.6, Scalar(180.0, 180.0, 180.0), 1, Imgproc.LINE_AA
                    )
                    val lColor = if (leftAct != null) Scalar(0.0, 255.0, 255.0) else Scalar(100.0, 100.0, 100.0)
                    if (leftAct != null) {
                        Imgproc.putText(
                            frame, leftAct, Point((hudX + 20).toDouble(), (hudY + 70).toDouble()),
                            Imgproc.FONT_HERSHEY_DUPLEX, 0.85, lColor, 2, Imgproc.LINE_AA
                        )
                        drawScrewArrow(frame, hudX + 130, hudY + 58, leftAct, lColor)
                    } else {
                        Imgproc.putText(
                            frame, "OK", Point((hudX + 20).toDouble(), (hudY + 70).toDouble()),
                            Imgproc.FONT_HERSHEY_DUPLEX, 0.85, lColor, 2, Imgproc.LINE_AA
                        )
                    }

                    Imgproc.putText(
                        frame, "RIGHT SCREW", Point((hudX + 260).toDouble(), (hudY + 30).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.6, Scalar(180.0, 180.0, 180.0), 1, Imgproc.LINE_AA
                    )
                    val rColor = if (rightAct != null) Scalar(0.0, 255.0, 255.0) else Scalar(100.0, 100.0, 100.0)
                    if (rightAct != null) {
                        Imgproc.putText(
                            frame, rightAct, Point((hudX + 260).toDouble(), (hudY + 70).toDouble()),
                            Imgproc.FONT_HERSHEY_DUPLEX, 0.85, rColor, 2, Imgproc.LINE_AA
                        )
                        drawScrewArrow(frame, hudX + 370, hudY + 58, rightAct, rColor)
                    } else {
                        Imgproc.putText(
                            frame, "OK", Point((hudX + 260).toDouble(), (hudY + 70).toDouble()),
                            Imgproc.FONT_HERSHEY_DUPLEX, 0.85, rColor, 2, Imgproc.LINE_AA
                        )
                    }
                }
            }
        }

        if (!detected) {
            Imgproc.putText(
                frame, "NO LASER IN ROI", Point(10.0, 28.0),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.7, Scalar(0.0, 60.0, 255.0), 2, Imgproc.LINE_AA
            )
        }

        Imgproc.putText(
            frame, "M. teama  |  01093087546", Point(10.0, (H - 10).toDouble()),
            Imgproc.FONT_HERSHEY_SIMPLEX, 0.45, Scalar(150.0, 150.0, 150.0), 1, Imgproc.LINE_AA
        )

        Imgproc.cvtColor(frame, frameRgba, Imgproc.COLOR_BGR2RGBA)
        val mainBitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(frameRgba, mainBitmap)

        Imgproc.resize(mask, maskSmall, Size(160.0, 120.0))
        Imgproc.cvtColor(maskSmall, maskRgba, Imgproc.COLOR_GRAY2RGBA)
        val maskBitmap = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(maskRgba, maskBitmap)

        for (c in contours) c.release()

        return ProcessResult(
            mainBitmap = mainBitmap,
            maskBitmap = maskBitmap,
            detected = detected,
            dx = dx,
            dy = dy,
            dist = dist,
            area = bestArea,
            nTotal = contours.size,
            nArea = nArea,
            nShape = nShape
        )
    }

    private fun getScrewActions(ex: Double, ey: Double, tol: Double): Pair<String?, String?> {
        if (abs(ex) <= tol && abs(ey) <= tol) return null to null
        val isLeft = ex < -tol
        val isRight = ex > tol
        val isTop = ey < -tol
        val isBottom = ey > tol
        var left: String? = null
        var right: String? = null

        when {
            isLeft && isTop -> left = "CCW"
            isRight && isTop -> right = "CCW"
            isLeft && isBottom -> left = "CW"
            isRight && isBottom -> right = "CW"
            isTop -> { left = "CCW"; right = "CCW" }
            isBottom -> { left = "CW"; right = "CW" }
            isLeft -> { left = "CW"; right = "CCW" }
            isRight -> { left = "CCW"; right = "CW" }
        }
        return left to right
    }

    private fun drawScrewArrow(frame: Mat, cx: Int, cy: Int, action: String, color: Scalar) {
        val r = 16.0
        val thickness = 2
        val headLen = 7.0
        val headAngle = Math.toRadians(30.0)

        Imgproc.ellipse(
            frame, Point(cx.toDouble(), cy.toDouble()), Size(r, r),
            0.0, 200.0, 340.0, color, thickness, Imgproc.LINE_AA
        )

        val tipDeg = if (action == "CW") 340.0 else 200.0
        val ar = Math.toRadians(tipDeg)
        val dx = if (action == "CW") -sin(ar) else sin(ar)
        val dy = if (action == "CW") cos(ar) else -cos(ar)

        val tipX = cx + r * cos(ar)
        val tipY = cy + r * sin(ar)
        val backAngle = atan2(-dy, -dx)

        val p1 = Point(tipX + headLen * cos(backAngle + headAngle), tipY + headLen * sin(backAngle + headAngle))
        val p2 = Point(tipX + headLen * cos(backAngle - headAngle), tipY + headLen * sin(backAngle - headAngle))
        val tip = Point(tipX, tipY)

        Imgproc.line(frame, tip, p1, color, thickness, Imgproc.LINE_AA)
        Imgproc.line(frame, tip, p2, color, thickness, Imgproc.LINE_AA)
    }
}
