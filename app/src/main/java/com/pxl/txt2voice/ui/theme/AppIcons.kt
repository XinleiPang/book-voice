package com.pxl.txt2voice.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 本项目用到的 Outlined 图标。
 *
 * 路径数据取自 material-icons-extended 1.7.8 的生成源码，形状与官方一致；
 * 自己声明能省掉整个扩展图标库（约 12000 个类）。
 * Check / Delete / List / PlayArrow / Settings / ArrowBack 由 material-icons-core 提供。
 */

private var pause: ImageVector? = null

val Icons.Outlined.Pause: ImageVector
    get() {
        if (pause != null) return pause!!
        pause = materialIcon(name = "Outlined.Pause") {
                materialPath {
                    moveTo(6.0f, 19.0f)
                    horizontalLineToRelative(4.0f)
                    lineTo(10.0f, 5.0f)
                    lineTo(6.0f, 5.0f)
                    verticalLineToRelative(14.0f)
                    close()
                    moveTo(14.0f, 5.0f)
                    verticalLineToRelative(14.0f)
                    horizontalLineToRelative(4.0f)
                    lineTo(18.0f, 5.0f)
                    horizontalLineToRelative(-4.0f)
                    close()
                }
            }
        return pause!!
    }

private var schedule: ImageVector? = null

val Icons.Outlined.Schedule: ImageVector
    get() {
        if (schedule != null) return schedule!!
        schedule = materialIcon(name = "Outlined.Schedule") {
                materialPath {
                    moveTo(11.99f, 2.0f)
                    curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                    reflectiveCurveToRelative(4.47f, 10.0f, 9.99f, 10.0f)
                    curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                    reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
                    close()
                    moveTo(12.0f, 20.0f)
                    curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
                    reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
                    reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
                    reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
                    close()
                    moveTo(12.5f, 7.0f)
                    lineTo(11.0f, 7.0f)
                    verticalLineToRelative(6.0f)
                    lineToRelative(5.25f, 3.15f)
                    lineToRelative(0.75f, -1.23f)
                    lineToRelative(-4.5f, -2.67f)
                    close()
                }
            }
        return schedule!!
    }

private var formatSize: ImageVector? = null

val Icons.Outlined.FormatSize: ImageVector
    get() {
        if (formatSize != null) return formatSize!!
        formatSize = materialIcon(name = "Outlined.FormatSize") {
                materialPath {
                    moveTo(9.0f, 4.0f)
                    verticalLineToRelative(3.0f)
                    horizontalLineToRelative(5.0f)
                    verticalLineToRelative(12.0f)
                    horizontalLineToRelative(3.0f)
                    lineTo(17.0f, 7.0f)
                    horizontalLineToRelative(5.0f)
                    lineTo(22.0f, 4.0f)
                    lineTo(9.0f, 4.0f)
                    close()
                    moveTo(3.0f, 12.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(7.0f)
                    horizontalLineToRelative(3.0f)
                    verticalLineToRelative(-7.0f)
                    horizontalLineToRelative(3.0f)
                    lineTo(12.0f, 9.0f)
                    lineTo(3.0f, 9.0f)
                    verticalLineToRelative(3.0f)
                    close()
                }
            }
        return formatSize!!
    }

private var graphicEq: ImageVector? = null

val Icons.Outlined.GraphicEq: ImageVector
    get() {
        if (graphicEq != null) return graphicEq!!
        graphicEq = materialIcon(name = "Outlined.GraphicEq") {
                materialPath {
                    moveTo(7.0f, 18.0f)
                    horizontalLineToRelative(2.0f)
                    lineTo(9.0f, 6.0f)
                    lineTo(7.0f, 6.0f)
                    verticalLineToRelative(12.0f)
                    close()
                    moveTo(11.0f, 22.0f)
                    horizontalLineToRelative(2.0f)
                    lineTo(13.0f, 2.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(20.0f)
                    close()
                    moveTo(3.0f, 14.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-4.0f)
                    lineTo(3.0f, 10.0f)
                    verticalLineToRelative(4.0f)
                    close()
                    moveTo(15.0f, 18.0f)
                    horizontalLineToRelative(2.0f)
                    lineTo(17.0f, 6.0f)
                    horizontalLineToRelative(-2.0f)
                    verticalLineToRelative(12.0f)
                    close()
                    moveTo(19.0f, 10.0f)
                    verticalLineToRelative(4.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-4.0f)
                    horizontalLineToRelative(-2.0f)
                    close()
                }
            }
        return graphicEq!!
    }

private var download: ImageVector? = null

val Icons.Outlined.Download: ImageVector
    get() {
        if (download != null) return download!!
        download = materialIcon(name = "Outlined.Download") {
                materialPath {
                    moveTo(19.0f, 9.0f)
                    horizontalLineToRelative(-4.0f)
                    lineTo(15.0f, 3.0f)
                    lineTo(9.0f, 3.0f)
                    verticalLineToRelative(6.0f)
                    lineTo(5.0f, 9.0f)
                    lineToRelative(7.0f, 7.0f)
                    lineToRelative(7.0f, -7.0f)
                    close()
                    moveTo(11.0f, 11.0f)
                    lineTo(11.0f, 5.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(6.0f)
                    horizontalLineToRelative(1.17f)
                    lineTo(12.0f, 13.17f)
                    lineTo(9.83f, 11.0f)
                    lineTo(11.0f, 11.0f)
                    close()
                    moveTo(5.0f, 18.0f)
                    horizontalLineToRelative(14.0f)
                    verticalLineToRelative(2.0f)
                    lineTo(5.0f, 20.0f)
                    close()
                }
            }
        return download!!
    }

private var uploadFile: ImageVector? = null

val Icons.Outlined.UploadFile: ImageVector
    get() {
        if (uploadFile != null) return uploadFile!!
        uploadFile = materialIcon(name = "Outlined.UploadFile") {
                materialPath {
                    moveTo(14.0f, 2.0f)
                    horizontalLineTo(6.0f)
                    curveTo(4.9f, 2.0f, 4.01f, 2.9f, 4.01f, 4.0f)
                    lineTo(4.0f, 20.0f)
                    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 1.99f, 2.0f)
                    horizontalLineTo(18.0f)
                    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                    verticalLineTo(8.0f)
                    lineTo(14.0f, 2.0f)
                    close()
                    moveTo(18.0f, 20.0f)
                    horizontalLineTo(6.0f)
                    verticalLineTo(4.0f)
                    horizontalLineToRelative(7.0f)
                    verticalLineToRelative(5.0f)
                    horizontalLineToRelative(5.0f)
                    verticalLineTo(20.0f)
                    close()
                    moveTo(8.0f, 15.01f)
                    lineToRelative(1.41f, 1.41f)
                    lineTo(11.0f, 14.84f)
                    verticalLineTo(19.0f)
                    horizontalLineToRelative(2.0f)
                    verticalLineToRelative(-4.16f)
                    lineToRelative(1.59f, 1.59f)
                    lineTo(16.0f, 15.01f)
                    lineTo(12.01f, 11.0f)
                    lineTo(8.0f, 15.01f)
                    close()
                }
            }
        return uploadFile!!
    }

private var menuBook: ImageVector? = null

val Icons.Outlined.MenuBook: ImageVector
    get() {
        if (menuBook != null) return menuBook!!
        menuBook = materialIcon(name = "Outlined.MenuBook") {
                materialPath {
                    moveTo(21.0f, 5.0f)
                    curveToRelative(-1.11f, -0.35f, -2.33f, -0.5f, -3.5f, -0.5f)
                    curveToRelative(-1.95f, 0.0f, -4.05f, 0.4f, -5.5f, 1.5f)
                    curveToRelative(-1.45f, -1.1f, -3.55f, -1.5f, -5.5f, -1.5f)
                    reflectiveCurveTo(2.45f, 4.9f, 1.0f, 6.0f)
                    verticalLineToRelative(14.65f)
                    curveToRelative(0.0f, 0.25f, 0.25f, 0.5f, 0.5f, 0.5f)
                    curveToRelative(0.1f, 0.0f, 0.15f, -0.05f, 0.25f, -0.05f)
                    curveTo(3.1f, 20.45f, 5.05f, 20.0f, 6.5f, 20.0f)
                    curveToRelative(1.95f, 0.0f, 4.05f, 0.4f, 5.5f, 1.5f)
                    curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
                    curveToRelative(1.65f, 0.0f, 3.35f, 0.3f, 4.75f, 1.05f)
                    curveToRelative(0.1f, 0.05f, 0.15f, 0.05f, 0.25f, 0.05f)
                    curveToRelative(0.25f, 0.0f, 0.5f, -0.25f, 0.5f, -0.5f)
                    verticalLineTo(6.0f)
                    curveTo(22.4f, 5.55f, 21.75f, 5.25f, 21.0f, 5.0f)
                    close()
                    moveTo(21.0f, 18.5f)
                    curveToRelative(-1.1f, -0.35f, -2.3f, -0.5f, -3.5f, -0.5f)
                    curveToRelative(-1.7f, 0.0f, -4.15f, 0.65f, -5.5f, 1.5f)
                    verticalLineTo(8.0f)
                    curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
                    curveToRelative(1.2f, 0.0f, 2.4f, 0.15f, 3.5f, 0.5f)
                    verticalLineTo(18.5f)
                    close()
                }
                materialPath {
                    moveTo(17.5f, 10.5f)
                    curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
                    verticalLineTo(9.24f)
                    curveTo(19.21f, 9.09f, 18.36f, 9.0f, 17.5f, 9.0f)
                    curveToRelative(-1.7f, 0.0f, -3.24f, 0.29f, -4.5f, 0.83f)
                    verticalLineToRelative(1.66f)
                    curveTo(14.13f, 10.85f, 15.7f, 10.5f, 17.5f, 10.5f)
                    close()
                }
                materialPath {
                    moveTo(13.0f, 12.49f)
                    verticalLineToRelative(1.66f)
                    curveToRelative(1.13f, -0.64f, 2.7f, -0.99f, 4.5f, -0.99f)
                    curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
                    verticalLineTo(11.9f)
                    curveToRelative(-0.79f, -0.15f, -1.64f, -0.24f, -2.5f, -0.24f)
                    curveTo(15.8f, 11.66f, 14.26f, 11.96f, 13.0f, 12.49f)
                    close()
                }
                materialPath {
                    moveTo(17.5f, 14.33f)
                    curveToRelative(-1.7f, 0.0f, -3.24f, 0.29f, -4.5f, 0.83f)
                    verticalLineToRelative(1.66f)
                    curveToRelative(1.13f, -0.64f, 2.7f, -0.99f, 4.5f, -0.99f)
                    curveToRelative(0.88f, 0.0f, 1.73f, 0.09f, 2.5f, 0.26f)
                    verticalLineToRelative(-1.52f)
                    curveTo(19.21f, 14.41f, 18.36f, 14.33f, 17.5f, 14.33f)
                    close()
                }
            }
        return menuBook!!
    }

private var stop: ImageVector? = null

val Icons.Outlined.Stop: ImageVector
    get() {
        if (stop != null) return stop!!
        stop = materialIcon(name = "Outlined.Stop") {
            materialPath {
                moveTo(6.0f, 6.0f)
                horizontalLineToRelative(12.0f)
                verticalLineToRelative(12.0f)
                horizontalLineTo(6.0f)
                close()
            }
        }
        return stop!!
    }
