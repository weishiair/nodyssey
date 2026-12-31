package io.github.nodyssey.ui.settings.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme

/**
 * Circular medallion artwork shared by the home header pill, settings summary dot, and gallery.
 *
 * Every holiday lives inside the same 64×64 circular seal so 24dp summary dots, 28dp header
 * badges, and 56dp preview emblems keep the geometric cadence of `PresetDot`. [desaturated] softens
 * unselected cells in the picker, matching the character-preset grid.
 */
@Composable
internal fun HolidayEmblem(
    holiday: Holiday,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = LocalPlazaDarkTheme.current,
    framed: Boolean = true,
    desaturated: Boolean = false,
) {
    val layers = remember(holiday) { holiday.emblemLayers() }
    val (plate, rim) = remember(holiday, darkTheme) { holiday.medallionPlate(darkTheme) }
    val clipCircle = remember {
        Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(1f, 1f, 63f, 63f))
        }
    }
    Canvas(modifier.size(32.dp)) {
        val side = size.minDimension
        translate((size.width - side) / 2f, (size.height - side) / 2f) {
            scale(side / 64f, pivot = Offset.Zero) {
                if (framed) {
                    drawCircle(
                        color = if (desaturated) plate.softDesaturated() else plate,
                        radius = 31f,
                        center = Offset(32f, 32f),
                    )
                }
                val drawArtwork: () -> Unit = {
                    layers.forEach { layer ->
                        val c = if (desaturated) layer.color.softDesaturated() else layer.color
                        if (layer.strokeWidth != null) {
                            drawPath(
                                path = layer.path,
                                color = c,
                                style = Stroke(width = layer.strokeWidth, cap = StrokeCap.Round),
                            )
                        } else {
                            drawPath(path = layer.path, color = c)
                        }
                    }
                }
                if (framed) {
                    clipPath(clipCircle) { drawArtwork() }
                    drawCircle(
                        color = if (desaturated) rim.softDesaturated() else rim,
                        radius = 30.25f,
                        center = Offset(32f, 32f),
                        style = Stroke(width = 1.5f),
                    )
                } else {
                    drawArtwork()
                }
            }
        }
    }
}

private data class EmblemLayer(
    val color: Color,
    val path: Path,
    val strokeWidth: Float? = null,
)

private fun fill(color: Color, data: String) =
    EmblemLayer(color, PathParser().parsePathString(data).toPath())

private fun stroke(color: Color, width: Float, data: String) =
    EmblemLayer(color, PathParser().parsePathString(data).toPath(), strokeWidth = width)

private fun Color.softDesaturated(): Color {
    val gray = 0.213f * red + 0.715f * green + 0.072f * blue
    return copy(
        red = lerp(gray, red, UNSELECTED_SATURATION),
        green = lerp(gray, green, UNSELECTED_SATURATION),
        blue = lerp(gray, blue, UNSELECTED_SATURATION),
    )
}

private const val UNSELECTED_SATURATION = 0.42f

private val Gold = Color(0xFFF5BF3B)
private val SoftGold = Color(0xFFFFE594)
private val Ivory = Color(0xFFFFFBF0)
private val Vermilion = Color(0xFFD6302B)
private val DeepCrimson = Color(0xFFB31C2E)
private val BrightCrimson = Color(0xFFDF324A)
private val Persimmon = Color(0xFFDB5B19)
private val Rose = Color(0xFFCC3266)
private val Peach = Color(0xFFF47E68)
private val Bamboo = Color(0xFF217A55)
private val BrightBamboo = Color(0xFF339E70)
private val PineDark = Color(0xFF135840)
private val PineLight = Color(0xFF207A5B)
private val DawnBlue = Color(0xFF2B5EC4)
private val DawnSky = Color(0xFF5389EA)
private val IndigoNight = Color(0xFF283266)
private val CloudBlue = Color(0xFF4D5DA6)
private val Violet = Color(0xFF7B4FC9)
private val DeepPlum = Color(0xFF3A1E4D)
private val PumpkinDark = Color(0xFFDB6114)
private val PumpkinBright = Color(0xFFF58826)

private fun Holiday.emblemLayers(): List<EmblemLayer> = when (this) {
    // 晨晓旭日圆章：初升暖金朝阳 + 晨蓝海平线 + 清冽晨星
    Holiday.NEW_YEAR -> listOf(
        // Soft morning halo behind the sun
        fill(SoftGold.copy(alpha = 0.55f), "M32 23A18 18 0 1 0 32 59A18 18 0 1 0 32 23Z"),
        // Rising golden sun disc
        fill(Gold, "M32 28A13 13 0 1 0 32 54A13 13 0 1 0 32 28Z"),
        fill(SoftGold, "M32 32A8.5 8.5 0 1 0 32 49A8.5 8.5 0 1 0 32 32Z"),
        // Layered dawn-blue horizon waves
        fill(DawnSky, "M0 41Q16 37 32 41Q48 45 64 40V64H0Z"),
        fill(DawnBlue, "M0 45Q18 42 36 46Q50 49 64 45V64H0Z"),
        // Shimmer reflection bars on water
        stroke(SoftGold, 2.2f, "M23 50H41 M27 55H37"),
        // Crisp 4-point New Year morning stars
        fill(Gold, "M46 13L47.8 18.2L53 20L47.8 21.8L46 27L44.2 21.8L39 20L44.2 18.2Z"),
        fill(DawnSky, "M19 16L20.3 19.7L24 21L20.3 22.3L19 26L17.7 22.3L14 21L17.7 19.7Z"),
    )

    // 宫灯鎏金圆章：圆润朱砂灯笼 + 鎏金帽与福菱 + 利落红穗
    Holiday.SPRING_FESTIVAL -> listOf(
        // Top hanging cord & bottom tassel
        stroke(Gold, 2.4f, "M32 7V14 M32 48V56"),
        fill(DeepCrimson, "M29 48H35L36.5 56.5H27.5Z"),
        fill(Gold, "M31 48H33V56.5H31Z"),
        // Lantern body with subtle warm center rib
        fill(DeepCrimson, "M22 16H42C56 19 56 43 42 46H22C8 43 8 19 22 16Z"),
        fill(Vermilion, "M24 16H40C50 20 50 42 40 46H24C14 42 14 20 24 16Z"),
        fill(Color(0xFFEB5042), "M28.5 16H35.5C41 22 41 40 35.5 46H28.5C23 40 23 22 28.5 16Z"),
        // Gold top and bottom rims
        fill(Gold, "M23 13Q23 11.5 24.5 11.5H39.5Q41 11.5 41 13V17H23Z"),
        fill(Gold, "M24 45H40V48Q40 49.5 38.5 49.5H25.5Q24 49.5 24 48Z"),
        // Centered gilded diamond medallion
        fill(SoftGold, "M32 23.5L39.5 31L32 38.5L24.5 31Z"),
        fill(Vermilion, "M32 27L36 31L32 35L28 31Z"),
        fill(Ivory, "M32 29.3L33.7 31L32 32.7L30.3 31Z"),
    )

    // 暖碗元宵圆章：三颗饱满白胖汤圆 + 绯橘圆碗 + 袅袅热气
    Holiday.LANTERN -> listOf(
        // Gentle rising steam wisps
        stroke(Gold, 2.2f, "M23 18Q20 14 23 10 M32 16Q29 12 32 8 M41 18Q38 14 41 10"),
        // Three plump tangyuan balls peeking above the rim
        fill(Color(0xFFF3DDB0), "M23 23A8.5 8.5 0 1 0 23 40A8.5 8.5 0 1 0 23 23Z"),
        fill(Ivory, "M22 23A7.5 7.5 0 1 0 22 38A7.5 7.5 0 1 0 22 23Z"),
        fill(Color(0xFFF3DDB0), "M41 23A8.5 8.5 0 1 0 41 40A8.5 8.5 0 1 0 41 23Z"),
        fill(Ivory, "M40 23A7.5 7.5 0 1 0 40 38A7.5 7.5 0 1 0 40 23Z"),
        fill(Color(0xFFF3DDB0), "M32 20A9 9 0 1 0 32 38A9 9 0 1 0 32 20Z"),
        fill(Ivory, "M31 20A8 8 0 1 0 31 36A8 8 0 1 0 31 20Z"),
        // Sleek persimmon bowl + rouge foot + gold stripe
        fill(Color(0xFFA82D4F), "M23 50H41V54Q41 55.5 39.5 55.5H24.5Q23 55.5 23 54Z"),
        fill(Persimmon, "M11 33Q32 37 53 33C51 47 43 52 32 52C21 52 13 47 11 33Z"),
        stroke(SoftGold, 2.4f, "M13.5 36.5Q32 40.5 50.5 36.5"),
        fill(SoftGold, "M32 42.5L33.4 45.1L36 46.5L33.4 47.9L32 50.5L30.6 47.9L28 46.5L30.6 45.1Z"),
    )

    // 双心蔷薇圆章：雕塑感叠心 + 暖金星芒
    Holiday.VALENTINE -> listOf(
        // Main wild-rose heart
        fill(Rose, "M30 49C10 36 10 19 21 17C26 16 29 19.5 30 22C31 19.5 34 16 39 17C50 19 50 36 30 49Z"),
        // Soft highlight curve on main heart
        stroke(Color(0xFFFFA8C5), 2.4f, "M18.5 26Q19 21.5 23.5 21"),
        // Companion warm peach-coral heart tucked bottom-right
        fill(Peach, "M42 52C30 44 30 33 37 32C40 31.5 41.5 33.5 42 35C42.5 33.5 44 31.5 47 32C54 33 54 44 42 52Z"),
        stroke(Ivory.copy(alpha = 0.75f), 1.8f, "M35.5 37.5Q36 35 38.5 34.8"),
        // Crisp sparkle star
        fill(Gold, "M48 13L49.5 17.5L54 19L49.5 20.5L48 25L46.5 20.5L42 19L46.5 17.5Z"),
    )

    // 青竹粽子圆章：极简几何粽身 + 露角糯白 + 暖金绑绳
    Holiday.DRAGON_BOAT -> listOf(
        // Subtle tucked bamboo-leaf tips framing the upper slopes
        fill(Bamboo, "M27 21Q20 15 16 20Q19 26 26 26Z M37 21Q44 15 48 20Q45 26 38 26Z"),
        // Main plump rounded triangular zongzi silhouette
        fill(Bamboo, "M13 44L26.5 20Q32 12.5 37.5 20L51 44Q54.5 51.5 46 51.5H18Q9.5 51.5 13 44Z"),
        // Glutinous rice white peeking softly at the upper fold
        fill(Ivory, "M22 33L28.5 21.5Q32 16.5 35.5 21.5L42 33L32 38Z"),
        // Overlapping bright bamboo leaf fold
        fill(BrightBamboo, "M14 43.5Q27 37.5 44 31.5L51 44Q54.5 51.5 46 51.5H18Q10.5 51.5 14 43.5Z"),
        fill(Bamboo, "M13 44L20.5 31.5Q32 38.5 49 47Q48 51.5 43 51.5H18Q9.5 51.5 13 44Z"),
        // Crisp golden-hemp criss-cross ribbon
        stroke(Gold, 2.5f, "M18 37.5Q30 43.5 48 47.5 M45 35.5Q33 43.5 16 48"),
    )

    // 鹊桥双星圆章：优雅银河星弧 + 织女牛郎双星
    Holiday.QIXI -> listOf(
        // Sweeping silver-violet magpie bridge arc
        fill(Violet, "M8 46C14 23 44 17 56 35C41 25 23 30 8 46Z"),
        fill(DawnSky.copy(alpha = 0.85f), "M11 46C19 27 42 21 55 35C42 28 26 33 11 46Z"),
        // Vega star (rose-pink, upper left)
        fill(Color(0xFFF0679C), "M22 10L24.8 18.2L33 21L24.8 23.8L22 32L19.2 23.8L11 21L19.2 18.2Z"),
        fill(Ivory, "M22 16L23.4 19.6L27 21L23.4 22.4L22 26L20.6 22.4L17 21L20.6 19.6Z"),
        // Altair star (sky blue, lower right)
        fill(DawnSky, "M44 31L46.6 38.4L54 41L46.6 43.6L44 51L41.4 43.6L34 41L41.4 38.4Z"),
        fill(Ivory, "M44 36.5L45.2 39.8L48.5 41L45.2 42.2L44 45.5L42.8 42.2L39.5 41L42.8 39.8Z"),
        // Companion gold stardust glints
        fill(Gold, "M46 13L47.2 16.3L50.5 17.5L47.2 18.7L46 22L44.8 18.7L41.5 17.5L44.8 16.3Z"),
        fill(SoftGold, "M21 44A2 2 0 1 0 21 48A2 2 0 1 0 21 44Z"),
    )

    // 明月玉兔圆章：深靛夜空内盘 + 鎏金满月 + 极简白玉兔与流云
    Holiday.MID_AUTUMN -> listOf(
        // Deep twilight indigo sky inside the seal so moon & rabbit glow on both light and dark UI
        fill(IndigoNight, "M0 0H64V64H0Z"),
        // Luminous full moon with soft highlight crescent
        fill(Gold, "M37 11A16 16 0 1 0 37 43A16 16 0 1 0 37 11Z"),
        fill(SoftGold, "M35.5 12.5A13.5 13.5 0 1 0 35.5 39.5A13.5 13.5 0 1 0 35.5 12.5Z"),
        // Subtle moon craters
        fill(Gold.copy(alpha = 0.55f), "M42 19A3.2 3.2 0 1 0 42 25.4A3.2 3.2 0 1 0 42 19Z M46.5 27.5A1.8 1.8 0 1 0 46.5 31.1A1.8 1.8 0 1 0 46.5 27.5Z"),
        // Minimalist white jade rabbit gazing upward with sculpted ears & fluffy tail
        fill(Ivory, "M14.5 44.5A3 3 0 1 0 14.5 50.5A3 3 0 1 0 14.5 44.5Z"),
        fill(Ivory, "M16 50C15 39 20.5 34.5 26 34.5C22.5 25 25.5 17.5 29.5 20.5C31.5 22 31.5 27.5 30.5 31.5C32.5 23 36.5 19.5 38 23.5C39 26.5 36.5 31.5 34.5 34C39.5 35.5 40 42 35.5 46.5L39 50Z"),
        fill(IndigoNight, "M33 36.5A1.35 1.35 0 1 0 33 39.2A1.35 1.35 0 1 0 33 36.5Z"),
        // Layered cloud ribbon across the base
        fill(CloudBlue, "M0 51Q12 45 23 50Q34 44 46 50Q55 46 64 51V64H0Z"),
        fill(Color(0xFF7B8FD9), "M18 55Q32 49 46 55Q55 52 64 56V64H0V56Q9 52 18 55Z"),
    )

    // 丹绯华星圆章：绯红仪典圆章 + 鎏金内环 + 立体五角主星与四星环耀（替代方正红旗杆）
    Holiday.NATIONAL_DAY -> listOf(
        // Ceremonial crimson seal disc with gentle top-left sheen
        fill(DeepCrimson, "M0 0H64V64H0Z"),
        fill(BrightCrimson, "M0 0H64V34Q32 46 0 28Z"),
        // Refined inner gold seal ring
        stroke(Gold.copy(alpha = 0.72f), 1.8f, "M32 7.5A24.5 24.5 0 1 0 32 56.5A24.5 24.5 0 1 0 32 7.5Z"),
        // Central 5-point gilded star with subtle faceted shading
        fill(SoftGold, "M29 17.5L32.4 27.2H42.6L34.4 33.2L37.5 43L29 37L20.5 43L23.6 33.2L15.4 27.2H25.6Z"),
        fill(Gold, "M29 17.5V37L37.5 43L34.4 33.2L42.6 27.2H32.4Z"),
        // Four smaller companion stars arching gracefully along the right rim
        fill(SoftGold, "M45.5 16L46.4 18.6H49.1L46.9 20.2L47.7 22.8L45.5 21.2L43.3 22.8L44.1 20.2L41.9 18.6H44.6Z"),
        fill(SoftGold, "M50.5 24L51.3 26.2H53.6L51.7 27.5L52.4 29.8L50.5 28.4L48.6 29.8L49.3 27.5L47.4 26.2H49.7Z"),
        fill(SoftGold, "M50 34.5L50.8 36.7H53.1L51.2 38L51.9 40.3L50 38.9L48.1 40.3L48.8 38L46.9 36.7H49.2Z"),
        fill(SoftGold, "M44.5 42.5L45.3 44.7H47.6L45.7 46L46.4 48.3L44.5 46.9L42.6 48.3L43.3 46L41.4 44.7H43.7Z"),
    )

    // 暮紫南瓜圆章：圆润南瓜 + 深紫魅影表情 + 绿蒂微星
    Holiday.HALLOWEEN -> listOf(
        // Curved green stem
        fill(Bamboo, "M29.5 20Q29.5 12 37.5 10L39.5 14Q34.5 15 34.5 20Z"),
        // Plump 3-rib pumpkin
        fill(PumpkinDark, "M32 20C10 14 9 53 32 49C55 53 54 14 32 20Z"),
        fill(PumpkinBright, "M32 19C20 19 20 50 32 50C44 50 44 19 32 19Z"),
        // Expressive deep-plum eyes, nose, and playful grin
        fill(DeepPlum, "M18.5 30L27 33.5Q20 38 18.5 30Z M45.5 30L37 33.5Q44 38 45.5 30Z M32 34L35 38.5H29Z"),
        fill(DeepPlum, "M20 40.5Q32 46.5 44 40.5Q40 47.5 32 47.5Q24 47.5 20 40.5Z"),
        // Subtle tooth notch & glint
        fill(PumpkinBright, "M26.5 42.5H29.5V45H26.5Z M35 42.5H38V45H35Z"),
        fill(Gold, "M15 15L16.1 18.1L19.2 19.2L16.1 20.3L15 23.4L13.9 20.3L10.8 19.2L13.9 18.1Z"),
    )

    // 松针浆果圆章：北欧几何二分松树 + 树顶金星 + 浆果红球
    Holiday.CHRISTMAS -> listOf(
        // Warm cedar trunk
        fill(Color(0xFF8C5135), "M28.5 47H35.5V54.5H28.5Z"),
        // Crisp 3-tier Scandinavian pine tree (lit left half + deep right half)
        fill(PineLight, "M32 15L44 28H39L48 38H42L51 48H13L22 38H16L25 28H20Z"),
        fill(PineDark, "M32 15L44 28H39L48 38H42L51 48H32Z"),
        // Subtle frosted garland lines
        stroke(SoftGold.copy(alpha = 0.78f), 1.8f, "M23 31Q32 35 41 31 M19 41Q32 46 45 41"),
        // Crowning 5-point gold star
        fill(Gold, "M32 7.5L34.1 12.6L39.6 13.1L35.4 16.7L36.7 22L32 19.1L27.3 22L28.6 16.7L24.4 13.1L29.9 12.6Z"),
        // Three bold holly-berry ornaments + gold bauble
        fill(BrightCrimson, "M25.5 32A3.1 3.1 0 1 0 25.5 38.2A3.1 3.1 0 1 0 25.5 32Z"),
        fill(BrightCrimson, "M37.5 38.5A3.1 3.1 0 1 0 37.5 44.7A3.1 3.1 0 1 0 37.5 38.5Z"),
        fill(BrightCrimson, "M35.5 23.8A2.5 2.5 0 1 0 35.5 28.8A2.5 2.5 0 1 0 35.5 23.8Z"),
        fill(SoftGold, "M23 41A2.3 2.3 0 1 0 23 45.6A2.3 2.3 0 1 0 23 41Z"),
        // Two gentle snow sparkles
        fill(Ivory, "M15 21A1.6 1.6 0 1 0 15 24.2A1.6 1.6 0 1 0 15 21Z M49 23A1.6 1.6 0 1 0 49 26.2A1.6 1.6 0 1 0 49 23Z"),
    )
}
