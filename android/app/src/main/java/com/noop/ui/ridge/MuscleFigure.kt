package com.noop.ui.ridge

import com.noop.ui.RidgeShade
import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.Region
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.noop.analytics.MuscleLoadEngine
import com.noop.data.LiftMuscle
import com.noop.ui.Ridge
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/** Silhouette sex corresponding to top-level keys in `assets/musclemap/body.json`. */
enum class BodySex(val jsonKey: String) {
    MALE("male"),
    FEMALE("female"),
    ;

    companion object {
        fun fromProfileSex(sex: String?): BodySex =
            if (sex.equals("female", ignoreCase = true)) FEMALE else MALE
    }
}

/** Anatomical side corresponding to `front` / `back` keys in `assets/musclemap/body.json`. */
enum class BodySide(val jsonKey: String, val label: String) {
    FRONT("front", "Front"),
    BACK("back", "Back"),
}

/** Ridge 2.0 Muscle map band colour tokens (`MuscleMap.dc.html`, D2-06). */
object MuscleBandColors {
    val silhouetteFill = RidgeShade.c22323B
    val silhouetteStroke = RidgeShade.cBEDCEB_a2E
    val muscleOutline = RidgeShade.c0A141A_a99
    val usualWorked = RidgeShade.c3B4C55
    val usualQuiet = RidgeShade.c2B3C46
    val aboveUsual = RidgeShade.cF3B35B
    val wellAbove = Ridge.stateDepleted // #D03E48
    val notLatelyFill = RidgeShade.c1C2B34
    val notLatelyStroke = Ridge.inkSubtle // #9DADB6

    fun fillFor(status: MuscleLoadEngine.MuscleStatus?): Color {
        if (status == null) return silhouetteFill
        return when (status.band) {
            MuscleLoadEngine.MuscleBand.USUAL ->
                if (status.windowLoad > 0.0) usualWorked else usualQuiet
            MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> aboveUsual
            MuscleLoadEngine.MuscleBand.WELL_ABOVE -> wellAbove
            MuscleLoadEngine.MuscleBand.NOT_LATELY -> notLatelyFill
        }
    }

    fun swatchFor(band: MuscleLoadEngine.MuscleBand): Color = when (band) {
        MuscleLoadEngine.MuscleBand.USUAL -> usualWorked
        MuscleLoadEngine.MuscleBand.ABOVE_USUAL -> aboveUsual
        MuscleLoadEngine.MuscleBand.WELL_ABOVE -> wellAbove
        MuscleLoadEngine.MuscleBand.NOT_LATELY -> notLatelyStroke
    }
}

/**
 * Map a `body.json` part slug to its [LiftMuscle] token (or null for non-muscle silhouette parts
 * such as head, hair, hands, knees, ankles, feet, and `tibialis`/shins per D2-21).
 */
internal fun mapBodySlugToMuscle(slug: String, side: BodySide): LiftMuscle? = when (slug) {
    "chest", "upper-chest", "lower-chest" -> LiftMuscle.chest
    "front-deltoid" -> LiftMuscle.frontDelts
    "deltoids" -> if (side == BodySide.FRONT) LiftMuscle.sideDelts else LiftMuscle.rearDelts
    "biceps" -> LiftMuscle.biceps
    "triceps" -> LiftMuscle.triceps
    "forearm" -> LiftMuscle.forearms
    "trapezius" -> LiftMuscle.traps
    "neck" -> LiftMuscle.neck
    "upper-back" -> LiftMuscle.upperBack
    "lower-back" -> LiftMuscle.lowerBack
    "abs", "upper-abs", "lower-abs" -> LiftMuscle.abs
    "obliques", "serratus" -> LiftMuscle.obliques
    "quadriceps", "inner-quad", "outer-quad", "hip-flexors" -> LiftMuscle.quads
    "hamstring" -> LiftMuscle.hamstrings
    "gluteal" -> LiftMuscle.glutes
    "adductors" -> LiftMuscle.adductors
    "calves" -> LiftMuscle.calves
    // D2-21: ignore shins (`tibialis`) and non-muscle silhouette anatomy.
    "tibialis", "head", "hair", "hands", "knees", "ankles", "feet" -> null
    else -> null
}

/** Parsed vector path geometry for one anatomical part in `body.json`. */
internal data class BodyPartGeometry(
    val slug: String,
    val muscle: LiftMuscle?,
    val paths: List<Path>,
    val bounds: RectF,
)

/** Parsed side (`front` or `back`) of `body.json`. */
internal data class BodySideGeometry(
    val viewBoxX: Float,
    val viewBoxY: Float,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val parts: List<BodyPartGeometry>,
)

/** Thread-safe in-memory cache of parsed `assets/musclemap/body.json` geometry. */
internal object MuscleFigureAssets {
    private const val ASSET_PATH = "musclemap/body.json"
    private val cache = ConcurrentHashMap<Pair<BodySex, BodySide>, BodySideGeometry>()

    @Volatile
    private var rootJson: JSONObject? = null

    fun load(context: Context, sex: BodySex, side: BodySide): BodySideGeometry? {
        val key = sex to side
        cache[key]?.let { return it }
        val root = rootJson ?: synchronized(this) {
            rootJson ?: runCatching {
                context.assets.open(ASSET_PATH).bufferedReader().use { JSONObject(it.readText()) }
            }.getOrNull()?.also { rootJson = it }
        } ?: return null

        val parsed = parseSide(root, sex, side) ?: return null
        cache[key] = parsed
        return parsed
    }

    private fun parseSide(root: JSONObject, sex: BodySex, side: BodySide): BodySideGeometry? {
        val sexObj = root.optJSONObject(sex.jsonKey) ?: return null
        val sideObj = sexObj.optJSONObject(side.jsonKey) ?: return null
        val vb = sideObj.optJSONArray("viewBox") ?: return null
        if (vb.length() < 4) return null

        val vbX = vb.optDouble(0, 0.0).toFloat()
        val vbY = vb.optDouble(1, 0.0).toFloat()
        val vbW = vb.optDouble(2, 727.0).toFloat().coerceAtLeast(1f)
        val vbH = vb.optDouble(3, 1280.0).toFloat().coerceAtLeast(1f)

        val partsArr = sideObj.optJSONArray("parts") ?: return null
        val parts = ArrayList<BodyPartGeometry>(partsArr.length())
        val parser = PathParser()

        for (i in 0 until partsArr.length()) {
            val partObj = partsArr.optJSONObject(i) ?: continue
            val slug = partObj.optString("slug", "").trim()
            if (slug.isEmpty()) continue
            val muscle = mapBodySlugToMuscle(slug, side)
            val pathStrings = ArrayList<String>()
            for (groupKey in listOf("common", "left", "right")) {
                val arr = partObj.optJSONArray(groupKey) ?: continue
                for (j in 0 until arr.length()) {
                    val d = arr.optString(j, "").trim()
                    if (d.isNotEmpty()) pathStrings.add(d)
                }
            }
            if (pathStrings.isEmpty()) continue

            val parsedPaths = ArrayList<Path>(pathStrings.size)
            val unionBounds = RectF()
            val tempRect = RectF()
            for (d in pathStrings) {
                val composePath = runCatching {
                    parser.clear()
                    parser.parsePathString(d).toPath()
                }.getOrNull() ?: continue
                composePath.asAndroidPath().computeBounds(tempRect, true)
                if (parsedPaths.isEmpty()) unionBounds.set(tempRect) else unionBounds.union(tempRect)
                parsedPaths.add(composePath)
            }
            if (parsedPaths.isNotEmpty()) {
                parts.add(
                    BodyPartGeometry(
                        slug = slug,
                        muscle = muscle,
                        paths = parsedPaths,
                        bounds = unionBounds,
                    ),
                )
            }
        }

        // Draw non-muscle silhouette parts first, then coarse muscles, then detailed overlays
        // (e.g. front-deltoid, upper-chest, upper-abs) on top so hit-testing and visuals stay crisp.
        val ordered = parts.sortedBy { p ->
            when {
                p.muscle == null -> 0
                p.slug in detailOverlaySlugs -> 2
                else -> 1
            }
        }
        return BodySideGeometry(vbX, vbY, vbW, vbH, ordered)
    }

    private val detailOverlaySlugs = setOf(
        "front-deltoid", "upper-chest", "lower-chest",
        "upper-abs", "lower-abs", "inner-quad", "outer-quad",
    )
}

/**
 * Resolve the effective [MuscleLoadEngine.MuscleStatus] for a body part.
 * On the back view, `upper-back` visually represents both `upperBack` and `lats` (since `body.json`
 * combines them into `upper-back`), so we display whichever of the two carries higher recent load.
 */
private fun resolvePartStatus(
    part: BodyPartGeometry,
    statuses: Map<LiftMuscle, MuscleLoadEngine.MuscleStatus>,
): MuscleLoadEngine.MuscleStatus? {
    val primary = part.muscle ?: return null
    val primaryStatus = statuses[primary]
    if (part.slug == "upper-back") {
        val latsStatus = statuses[LiftMuscle.lats]
        if (latsStatus != null && primaryStatus != null) {
            return if (latsStatus.ratioVsUsual > primaryStatus.ratioVsUsual ||
                (latsStatus.ratioVsUsual == primaryStatus.ratioVsUsual && latsStatus.windowLoad > primaryStatus.windowLoad)
            ) {
                latsStatus
            } else {
                primaryStatus
            }
        }
        return primaryStatus ?: latsStatus
    }
    return primaryStatus
}

/**
 * Compose vector renderer for one side (`FRONT` or `BACK`) of the MIT-licensed `body.json` figure,
 * coloured with Ridge 2.0's 4 muscle bands and supporting per-muscle tap hit-testing (`R2-S6-05`).
 */
@Composable
fun MuscleFigure(
    sex: BodySex,
    side: BodySide,
    statuses: Map<LiftMuscle, MuscleLoadEngine.MuscleStatus>,
    selectedMuscle: LiftMuscle? = null,
    onSelectMuscle: (LiftMuscle) -> Unit,
    modifier: Modifier = Modifier,
    colorOverride: ((LiftMuscle) -> Color?)? = null,
) {
    val context = LocalContext.current
    val geometry = remember(sex, side) { MuscleFigureAssets.load(context, sex, side) }

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = "${side.label} of body, muscles coloured by recent load"
            }
            .pointerInput(geometry, statuses) {
                if (geometry == null) return@pointerInput
                detectTapGestures { offset ->
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (w <= 0f || h <= 0f) return@detectTapGestures
                    val scale = min(w / geometry.viewBoxW, h / geometry.viewBoxH)
                    val offsetX = (w - geometry.viewBoxW * scale) / 2f
                    val offsetY = (h - geometry.viewBoxH * scale) / 2f

                    val svgX = (offset.x - offsetX) / scale + geometry.viewBoxX
                    val svgY = (offset.y - offsetY) / scale + geometry.viewBoxY

                    val hit = hitTestPart(geometry, svgX, svgY)
                    if (hit != null) {
                        val effective = resolvePartStatus(hit, statuses)?.muscle ?: hit.muscle
                        if (effective != null) onSelectMuscle(effective)
                    }
                }
            },
    ) {
        val geom = geometry ?: return@Canvas
        val scale = min(size.width / geom.viewBoxW, size.height / geom.viewBoxH)
        val offsetX = (size.width - geom.viewBoxW * scale) / 2f
        val offsetY = (size.height - geom.viewBoxH * scale) / 2f

        val baseStrokeWidth = 1.6f / scale.coerceAtLeast(0.05f)
        val dashLength = 7f / scale.coerceAtLeast(0.05f)
        val dashedEffect = PathEffect.dashPathEffect(floatArrayOf(dashLength, dashLength * 0.85f), 0f)

        withTransform({
            translate(left = offsetX - geom.viewBoxX * scale, top = offsetY - geom.viewBoxY * scale)
            scale(scaleX = scale, scaleY = scale, pivot = androidx.compose.ui.geometry.Offset.Zero)
        }) {
            for (part in geom.parts) {
                if (part.muscle == null) {
                    for (path in part.paths) {
                        drawPath(path = path, color = MuscleBandColors.silhouetteFill)
                        drawPath(
                            path = path,
                            color = MuscleBandColors.silhouetteStroke,
                            style = Stroke(width = baseStrokeWidth * 0.7f),
                        )
                    }
                } else {
                    val status = resolvePartStatus(part, statuses)
                    val resolvedMuscle = status?.muscle ?: part.muscle
                    val fill = colorOverride?.invoke(resolvedMuscle) ?: MuscleBandColors.fillFor(status)
                    val isNotLately = colorOverride == null && status?.band == MuscleLoadEngine.MuscleBand.NOT_LATELY
                    val isSelected = selectedMuscle != null &&
                        (part.muscle == selectedMuscle || (part.slug == "upper-back" && selectedMuscle == LiftMuscle.lats))

                    for (path in part.paths) {
                        drawPath(path = path, color = fill)
                        when {
                            isSelected -> drawPath(
                                path = path,
                                color = Ridge.ink,
                                style = Stroke(width = baseStrokeWidth * 1.8f),
                            )
                            isNotLately -> drawPath(
                                path = path,
                                color = MuscleBandColors.notLatelyStroke,
                                style = Stroke(width = baseStrokeWidth * 1.1f, pathEffect = dashedEffect),
                            )
                            else -> drawPath(
                                path = path,
                                color = MuscleBandColors.muscleOutline,
                                style = Stroke(width = baseStrokeWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Hit-test SVG coordinates `(svgX, svgY)` against muscle parts in reverse draw order (topmost first). */
private fun hitTestPart(geometry: BodySideGeometry, svgX: Float, svgY: Float): BodyPartGeometry? {
    val ix = svgX.roundToInt()
    val iy = svgY.roundToInt()
    val clipRegion = Region()
    val pathRegion = Region()
    val bounds = RectF()

    for (part in geometry.parts.asReversed()) {
        if (part.muscle == null) continue
        if (!part.bounds.contains(svgX, svgY)) continue
        for (path in part.paths) {
            val androidPath = path.asAndroidPath()
            androidPath.computeBounds(bounds, true)
            if (!bounds.contains(svgX, svgY)) continue
            clipRegion.set(
                bounds.left.toInt() - 2,
                bounds.top.toInt() - 2,
                bounds.right.toInt() + 2,
                bounds.bottom.toInt() + 2,
            )
            pathRegion.setPath(androidPath, clipRegion)
            if (pathRegion.contains(ix, iy)) return part
        }
    }
    return null
}
