package br.com.ceratodash.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import br.com.ceratodash.data.AlertLimits
import br.com.ceratodash.data.DashLayout
import br.com.ceratodash.data.Eco
import br.com.ceratodash.data.EcoLevel
import br.com.ceratodash.data.EcoSettings
import br.com.ceratodash.data.Hotspot
import br.com.ceratodash.data.Trip
import br.com.ceratodash.obd.LiveHistory
import br.com.ceratodash.obd.Telemetry
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Painel desenhado direto no Canvas, com quatro layouts (veja DashLayout): Clássico, Economia, Esportivo e Mínimo.
 * Máximo de 30 quadros por segundo. Só anima enquanto os ponteiros se movem ou a barra pisca.
 * No conta-giros, a faixa verde e o marcador verde mostram a rotação econômica aprendida (ou definida pelo dono);
 * sem faixa, nada é desenhado.
 */
class DashboardView(context: Context) : View(context) {

    private companion object {
        const val START = 150f
        const val SWEEP = 240f
        const val SEGMENTS = 24
        const val RPM_MAX = 8000f
    }

    /** Escala de um gauge. Posições dos traços e textos são calculadas uma vez, não a cada quadro. */
    private class Gauge(
        val max: Float, minorStep: Float, labelStep: Float, labelDiv: Float,
        val redFrom: Float, val unit: String
    ) {
        val n = (max / minorStep).toInt() + 1
        val cosT = FloatArray(n)
        val sinT = FloatArray(n)
        val major = BooleanArray(n)
        val labels = arrayOfNulls<String>(n)

        init {
            for (k in 0 until n) {
                val v = k * minorStep
                val ang = Math.toRadians((START + SWEEP * v / max).toDouble())
                cosT[k] = cos(ang).toFloat()
                sinT[k] = sin(ang).toFloat()
                val q = v / labelStep
                major[k] = abs(q - Math.round(q)) < 0.001f
                if (major[k]) labels[k] = (v / labelDiv).toInt().toString()
            }
        }
    }

    private val rpmGauge = Gauge(RPM_MAX, 500f, 1000f, 1000f, 6500f, "rpm")
    private val speedGauge = Gauge(240f, 20f, 40f, 1f, 1000f, "km/h")

    private class Card(val label: String, val value: String, val color: Int, val key: String?)

    private var t = Telemetry()
    var limits = AlertLimits()
        set(v) {
            field = v
            refreshCards()
        }
    var eco = EcoSettings()
        set(v) {
            field = v
            refreshCards()
        }

    /** Viagem em andamento (para os dados de viagem do layout Economia). */
    var trip: Trip? = null
        set(v) {
            field = v
            refreshCards()
        }
    var layout: DashLayout = DashLayout.CLASSICO
        set(v) {
            field = v
            refreshCards()
        }
    private var dRpm = 0f
    private var dSpeed = 0f
    private var lastFrame = 0L

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val tmp = RectF()
    private val arcRect = RectF()
    private val ecoRect = RectF()
    private val spark = Path()
    private val buf = FloatArray(LiveHistory.history.size)

    private val carPath = Path().apply {
        moveTo(5f, 27f)
        lineTo(3.5f, 20f)
        cubicTo(3.2f, 17.5f, 6f, 16.5f, 12f, 16f)
        lineTo(26f, 14.5f)
        cubicTo(33f, 8f, 41f, 5f, 52f, 5f)
        cubicTo(62f, 5f, 70f, 8.5f, 76f, 14f)
        lineTo(91f, 17f)
        cubicTo(96f, 18f, 98.5f, 21f, 98f, 25f)
        lineTo(96.5f, 27f)
        close()
    }
    private val windowPath = Path().apply {
        moveTo(29f, 14f)
        lineTo(37f, 8.2f)
        cubicTo(40f, 7f, 46f, 6.3f, 51f, 6.3f)
        lineTo(51f, 14f)
        close()
        moveTo(54f, 14f)
        lineTo(54f, 6.3f)
        cubicTo(62f, 6.5f, 67f, 9f, 72f, 14f)
        close()
    }
    private val bodyShader = LinearGradient(
        0f, 5f, 0f, 27f, 0xFF3A444F.toInt(), 0xFF0E1216.toInt(), Shader.TileMode.CLAMP
    )
    private var carBitmap: Bitmap? = CarPhoto.load(context)
    private val photoRect = RectF()
    private val clip = Path()

    /** A frente do carro na foto aponta para a esquerda? (espelha os pontos interativos) */
    var facingLeft = true

    /** Chamado quando o usuário toca num ponto interativo (só existem com foto, no layout Clássico). */
    var onHotspot: ((Hotspot) -> Unit)? = null

    /** Recarrega a foto (depois de escolher outra nos Ajustes). */
    fun reloadPhoto() {
        val old = carBitmap
        carBitmap = CarPhoto.load(context)
        old?.recycle()
        invalidate()
    }

    private var cardList: List<Card> = cards()
    private var ecoCards: List<Card> = cardsEconomy()

    private fun refreshCards() {
        cardList = cards()
        ecoCards = cardsEconomy()
        invalidate()
    }

    fun update(newT: Telemetry) {
        t = newT
        // Os cartões só mudam quando chega dado novo (poucas vezes por segundo), não a cada quadro.
        refreshCards()
    }

    private fun withAlpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a shl 24)

    private fun put(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: Typeface, align: Paint.Align = Paint.Align.CENTER) {
        text.color = color
        text.typeface = face
        text.textSize = size
        text.textAlign = align
        c.drawText(s, x, y, text)
    }

    private fun levelColor(l: EcoLevel): Int = when (l) {
        EcoLevel.BOM -> Theme.OK
        EcoLevel.ATENCAO -> Theme.WARN
        EcoLevel.ALTO -> Theme.DANGER
    }

    private fun waterColor(coolant: Float?): Int = when {
        coolant == null -> Theme.MUTED
        coolant >= limits.waterDanger -> Theme.DANGER
        coolant >= limits.waterWarn -> Theme.WARN
        coolant < 60f -> Theme.INFO
        else -> Theme.OK
    }

    /** Nível de combustível: vermelho abaixo do alerta (10%), amarelo abaixo de 20%. */
    private fun fuelColor(level: Float?): Int = when {
        level == null -> Theme.MUTED
        level < limits.fuelLow -> Theme.DANGER
        level < 20f -> Theme.WARN
        else -> Theme.TEXT
    }

    private fun voltColor(volt: Float?): Int = when {
        volt == null -> Theme.MUTED
        volt < limits.voltLow || volt > limits.voltHigh -> Theme.DANGER
        volt < 12.2f -> Theme.WARN
        else -> Theme.OK
    }

    /** Cor do consumo instantâneo (verde, amarelo ou vermelho conforme os limites de Ajustes). */
    private fun consColor(): Int {
        val l100 = t.litersPer100km ?: return if (t.litersPerHour != null) Theme.TEXT else Theme.MUTED
        return levelColor(Eco.level(l100, eco))
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(Theme.BG)

        val targetRpm = t.rpm ?: 0f
        val targetSpeed = t.speed ?: 0f
        // Ponteiro suave: cerca de 95% do caminho em 150 ms, independente da taxa de quadros.
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 33L else (now - lastFrame).coerceIn(1L, 100L)
        lastFrame = now
        val k = 1f - exp(-dt / 50f)
        dRpm += (targetRpm - dRpm) * k
        dSpeed += (targetSpeed - dSpeed) * k

        val blinking = (t.rpm ?: 0f) >= limits.rpmMax - 300f
        when (layout) {
            DashLayout.CLASSICO -> drawClassic(c, w, h, now, blinking)
            DashLayout.ECONOMIA -> drawEconomy(c, w, h, now, blinking)
            DashLayout.ESPORTIVO -> drawSport(c, w, h, now, blinking)
            DashLayout.MINIMO -> drawMinimal(c, w, h)
        }

        if (blinking || abs(targetRpm - dRpm) > 1f || abs(targetSpeed - dSpeed) > 0.3f) {
            // Máximo de 30 quadros por segundo (o padrão seria a taxa da tela, 60 ou mais).
            postInvalidateDelayed(33)
        } else {
            lastFrame = 0L
        }
    }

    private fun rpmText() = if (t.rpm != null) dRpm.toInt().toString() else "--"
    private fun speedText() = if (t.speed != null) dSpeed.toInt().toString() else "--"

    // ---------------------------------------------------------------- Clássico
    private fun drawClassic(c: Canvas, w: Float, h: Float, now: Long, blinking: Boolean) {
        val r = minOf(w * 0.15f, h * 0.34f)
        val cy = h * 0.42f
        drawGauge(c, rpmGauge, w * 0.155f, cy, r, dRpm, rpmText(), true)
        drawGauge(c, speedGauge, w * 0.845f, cy, r, dSpeed, speedText(), false)
        drawRpmBar(c, w * 0.35f, h * 0.07f, w * 0.30f, h * 0.05f, now, blinking)
        // O carro fica mais baixo que o centro dos gauges, para ocupar o espaço entre a barra de rotação e os cartões.
        drawCar(c, w * 0.5f, h * 0.50f, w * 0.327f, h)
        drawCards(c, w, h, cardList)
    }

    // ---------------------------------------------------------------- Economia
    private fun drawEconomy(c: Canvas, w: Float, h: Float, now: Long, blinking: Boolean) {
        val r = minOf(w * 0.15f, h * 0.34f)
        val cy = h * 0.42f
        drawGauge(c, rpmGauge, w * 0.155f, cy, r, dRpm, rpmText(), true)
        drawGauge(c, speedGauge, w * 0.845f, cy, r, dSpeed, speedText(), false)
        drawRpmBar(c, w * 0.35f, h * 0.06f, w * 0.30f, h * 0.04f, now, blinking)

        val cx = w * 0.5f
        val l100 = t.litersPer100km
        val lph = t.litersPerHour
        val sub = maxOf(context.sp(Theme.MIN_SIZE), h * 0.03f)
        put(c, "Consumo agora", cx, h * 0.205f, context.sp(Theme.LABEL), Theme.MUTED, Theme.bodyMedium)
        val bigSize = minOf(context.sp(72f), h * 0.15f)
        when {
            l100 != null -> {
                put(c, Eco.fmtCons(eco.unit, l100), cx, h * 0.345f, bigSize, consColor(), Theme.numBold)
                put(c, eco.unit.label, cx, h * 0.405f, context.sp(Theme.LABEL), Theme.MUTED, Theme.bodyMedium)
                drawEcoBar(c, cx - w * 0.15f, h * 0.435f, w * 0.30f, context.dp(14).toFloat(), Eco.barFraction(l100, eco))
            }
            lph != null -> {
                put(c, Eco.fmtLph(lph), cx, h * 0.345f, bigSize, Theme.TEXT, Theme.numBold)
                put(c, "L/h (parado)", cx, h * 0.405f, context.sp(Theme.LABEL), Theme.MUTED, Theme.bodyMedium)
            }
            else -> {
                put(c, "--", cx, h * 0.345f, bigSize, Theme.MUTED, Theme.numBold)
                put(c, "o carro não informou os sensores do consumo", cx, h * 0.405f, sub, Theme.MUTED, Theme.body)
            }
        }
        if (t.consSource == "MAP") put(c, "estimado pela pressão do coletor", cx, h * 0.50f, sub, Theme.MUTED, Theme.body)

        // Rotação econômica: mostra se está na faixa verde, ou o progresso do aprendizado.
        val rpmLine: String
        val rpmColor: Int
        if (eco.hasBand) {
            if (Eco.inEcoRpm(t.rpm, eco)) {
                rpmLine = "Rotação na faixa econômica"
                rpmColor = Theme.OK
            } else {
                rpmLine = "Faixa econômica: ${eco.bandFrom} a ${eco.bandTo} rpm"
                rpmColor = Theme.MUTED
            }
        } else {
            rpmLine = "Aprendendo sua rotação econômica: " + String.format("%.0f", eco.learnedKm) + " de " + String.format("%.0f", eco.learnNeedKm) + " km"
            rpmColor = Theme.MUTED
        }
        put(c, rpmLine, cx, h * 0.585f, context.sp(Theme.TEXT_SIZE) * 0.9f, rpmColor, Theme.bodyMedium)
        val trip100 = trip?.litersPer100km
        put(c, "Média da viagem: " + (if (trip100 != null) Eco.fmtCons(eco.unit, trip100) + " " + eco.unit.short else "--"), cx, h * 0.655f, context.sp(Theme.TEXT_SIZE) * 0.9f, Theme.TEXT, Theme.bodyMedium)
        put(c, "CO₂ estimado agora: " + (if (t.co2GPerKm != null) Eco.fmtCo2(t.co2GPerKm) + " g/km" else "--"), cx, h * 0.72f, sub, Theme.MUTED, Theme.body)
        drawCards(c, w, h, ecoCards)
    }

    // ---------------------------------------------------------------- Esportivo
    private fun drawSport(c: Canvas, w: Float, h: Float, now: Long, blinking: Boolean) {
        // Luzes de troca de marcha em toda a largura.
        drawRpmBar(c, w * 0.05f, h * 0.06f, w * 0.90f, h * 0.07f, now, blinking)
        put(c, speedText(), w * 0.5f, h * 0.66f, minOf(context.sp(220f), h * 0.46f), Theme.TEXT, Theme.numBold)
        put(c, "km/h", w * 0.5f, h * 0.745f, context.sp(26f), Theme.MUTED, Theme.bodyMedium)
        val size = minOf(context.sp(72f), h * 0.14f)
        val inBand = Eco.inEcoRpm(t.rpm, eco)
        drawTile(c, w * 0.14f, h * 0.45f, "rpm", rpmText(), if (inBand) Theme.OK else Theme.TEXT, size)
        val l100 = t.litersPer100km
        val consValue = when {
            l100 != null -> Eco.fmtCons(eco.unit, l100)
            t.litersPerHour != null -> Eco.fmtLph(t.litersPerHour)
            else -> "--"
        }
        val consLabel = if (l100 != null) "Consumo (${eco.unit.short})" else if (t.litersPerHour != null) "Consumo (L/h)" else "Consumo"
        drawTile(c, w * 0.86f, h * 0.45f, consLabel, consValue, consColor(), size)
        val water = t.coolant?.toInt()?.toString() ?: "--"
        val volt = t.voltage?.let { Eco.fmt1(it) } ?: "--"
        val fuelTank = t.fuelLevel?.toInt()?.toString() ?: "--"
        put(c, "Água $water °C     Bateria $volt V     Combustível $fuelTank%", w * 0.5f, h * 0.92f, context.sp(Theme.TEXT_SIZE), Theme.MUTED, Theme.bodyMedium)
    }

    // ---------------------------------------------------------------- Mínimo
    private fun drawMinimal(c: Canvas, w: Float, h: Float) {
        val size = minOf(context.sp(120f), h * 0.22f)
        drawTile(c, w * 0.27f, h * 0.30f, "Velocidade (km/h)", speedText(), Theme.TEXT, size)
        drawTile(c, w * 0.73f, h * 0.30f, "Rotação (rpm)", rpmText(), if (Eco.inEcoRpm(t.rpm, eco)) Theme.OK else Theme.TEXT, size)
        val l100 = t.litersPer100km
        val consValue = when {
            l100 != null -> Eco.fmtCons(eco.unit, l100)
            t.litersPerHour != null -> Eco.fmtLph(t.litersPerHour)
            else -> "--"
        }
        val consLabel = if (l100 != null) "Consumo (${eco.unit.short})" else if (t.litersPerHour != null) "Consumo (L/h)" else "Consumo"
        drawTile(c, w * 0.27f, h * 0.76f, consLabel, consValue, consColor(), size)
        drawTile(c, w * 0.73f, h * 0.76f, "Água (°C)", t.coolant?.toInt()?.toString() ?: "--", waterColor(t.coolant), size)
    }

    /** Um número grande com o rótulo em cima, centrado em (cx, cy). */
    private fun drawTile(c: Canvas, cx: Float, cy: Float, label: String, value: String, color: Int, size: Float) {
        put(c, label, cx, cy - size * 0.62f, maxOf(context.sp(Theme.LABEL), size * 0.2f), Theme.MUTED, Theme.bodyMedium)
        put(c, value, cx, cy + size * 0.34f, size, color, Theme.numBold)
    }

    // ---------------------------------------------------------------- Medidor de consumo (Clássico)
    private fun drawEcoMeter(c: Canvas, cx: Float, baseY: Float, barW: Float, valueSize: Float) {
        val l100 = t.litersPer100km
        val lph = t.litersPerHour
        val est = if (t.consSource == "MAP") " est." else ""
        when {
            l100 != null -> {
                put(c, Eco.fmtCons(eco.unit, l100) + " " + eco.unit.short + est, cx, baseY, valueSize, consColor(), Theme.numSemi)
                drawEcoBar(c, cx - barW / 2, baseY + context.dp(10), barW, context.dp(10).toFloat(), Eco.barFraction(l100, eco))
            }
            lph != null -> put(c, Eco.fmtLph(lph) + " L/h" + est, cx, baseY, valueSize, Theme.TEXT, Theme.numSemi)
            else -> put(c, "Consumo --", cx, baseY, valueSize, Theme.MUTED, Theme.numSemi)
        }
    }

    /** Barra verde, amarela e vermelha, com um marcador no consumo atual. */
    private fun drawEcoBar(c: Canvas, left: Float, top: Float, w: Float, h: Float, frac: Float) {
        val g = Eco.greenEnd(eco)
        val y = Eco.yellowEnd(eco)
        fill.color = Theme.OK
        tmp.set(left, top, left + w * g, top + h)
        c.drawRoundRect(tmp, h / 2, h / 2, fill)
        fill.color = Theme.WARN
        tmp.set(left + w * g, top, left + w * y, top + h)
        c.drawRect(tmp, fill)
        fill.color = Theme.DANGER
        tmp.set(left + w * y, top, left + w, top + h)
        c.drawRoundRect(tmp, h / 2, h / 2, fill)
        val x = left + w * frac
        fill.color = Theme.TEXT
        tmp.set(x - context.dp(2), top - context.dp(4), x + context.dp(2), top + h + context.dp(4))
        c.drawRoundRect(tmp, context.dp(2).toFloat(), context.dp(2).toFloat(), fill)
    }

    // ---------------------------------------------------------------- Gauge
    private fun drawGauge(c: Canvas, g: Gauge, cx: Float, cy: Float, r: Float, value: Float, valueText: String, ecoBand: Boolean) {
        val sw = r * 0.11f
        val rect = arcRect
        rect.set(cx - r + sw / 2, cy - r + sw / 2, cx + r - sw / 2, cy + r - sw / 2)
        arcPaint.strokeWidth = sw
        arcPaint.color = Theme.HIGH
        c.drawArc(rect, START, SWEEP, false, arcPaint)

        val frac = (value / g.max).coerceIn(0f, 1f)
        val redFrac = (g.redFrom / g.max).coerceIn(0f, 1f)
        if (redFrac < 1f) {
            arcPaint.color = withAlpha(Theme.ACCENT, 80)
            c.drawArc(rect, START + SWEEP * redFrac, SWEEP * (1f - redFrac), false, arcPaint)
        }
        val inBand = ecoBand && Eco.inEcoRpm(t.rpm, eco)
        if (frac > 0.002f) {
            arcPaint.color = if (inBand) Theme.OK else Theme.INFO
            c.drawArc(rect, START, SWEEP * minOf(frac, redFrac), false, arcPaint)
            if (frac > redFrac) {
                arcPaint.color = Theme.ACCENT
                c.drawArc(rect, START + SWEEP * redFrac, SWEEP * (frac - redFrac), false, arcPaint)
            }
        }

        // Faixa verde da rotação econômica (só se o carro já aprendeu a faixa ou o dono definiu uma).
        val from = eco.bandFrom
        val to = eco.bandTo
        val best = eco.bestRpm
        if (ecoBand && from != null && to != null && best != null) {
            val a = (from / g.max).coerceIn(0f, 1f)
            val b = (to / g.max).coerceIn(0f, 1f)
            val ob = r + sw * 0.35f
            ecoRect.set(cx - ob, cy - ob, cx + ob, cy + ob)
            arcPaint.strokeWidth = sw * 0.3f
            arcPaint.color = Theme.OK
            c.drawArc(ecoRect, START + SWEEP * a, SWEEP * (b - a), false, arcPaint)
            arcPaint.strokeWidth = sw
            val ang = Math.toRadians((START + SWEEP * (best / g.max).coerceIn(0f, 1f)).toDouble())
            val mx = cx + cos(ang).toFloat() * ob
            val my = cy + sin(ang).toFloat() * ob
            fill.color = Theme.BG
            c.drawCircle(mx, my, sw * 0.62f, fill)
            fill.color = Theme.OK
            c.drawCircle(mx, my, sw * 0.46f, fill)
        }

        line.color = Theme.MUTED
        text.color = Theme.MUTED
        text.typeface = Theme.numSemi
        text.textAlign = Paint.Align.CENTER
        text.textSize = maxOf(context.sp(Theme.MIN_SIZE), r * 0.11f)
        for (i in 0 until g.n) {
            val major = g.major[i]
            val r1 = r * (if (major) 0.70f else 0.77f)
            val r2 = r * 0.83f
            line.strokeWidth = if (major) r * 0.022f else r * 0.012f
            val ca = g.cosT[i]
            val sa = g.sinT[i]
            c.drawLine(cx + ca * r1, cy + sa * r1, cx + ca * r2, cy + sa * r2, line)
            val lbl = g.labels[i]
            if (lbl != null) c.drawText(lbl, cx + ca * r * 0.58f, cy + sa * r * 0.58f + r * 0.04f, text)
        }

        if (frac > 0.002f) {
            val ang = Math.toRadians((START + SWEEP * frac).toDouble())
            line.color = Theme.TEXT
            line.strokeWidth = r * 0.03f
            val ca = cos(ang).toFloat()
            val sa = sin(ang).toFloat()
            c.drawLine(cx + ca * r * 0.80f, cy + sa * r * 0.80f, cx + ca * r * 0.97f, cy + sa * r * 0.97f, line)
        }

        // Valor principal: 96 sp, reduzido só se não couber dentro do arco.
        put(c, valueText, cx, cy + r * 0.16f, minOf(context.sp(Theme.VALUE_MAIN), r * 0.5f), Theme.TEXT, Theme.numBold)
        put(c, g.unit, cx, cy + r * 0.45f, maxOf(context.sp(Theme.LABEL), r * 0.13f), Theme.MUTED, Theme.bodyMedium)
    }

    /** Barra de rotação em segmentos. Os segmentos na faixa econômica ficam verdes. Pisca perto do limite. */
    private fun drawRpmBar(c: Canvas, left: Float, top: Float, barW: Float, barH: Float, now: Long, blinking: Boolean) {
        val gap = context.dp(3).toFloat()
        val sw = (barW - gap * (SEGMENTS - 1)) / SEGMENTS
        val lit = Math.ceil((dRpm / RPM_MAX * SEGMENTS).toDouble()).toInt().coerceIn(0, SEGMENTS)
        val off = blinking && (now / 120L) % 2L == 0L
        for (i in 0 until SEGMENTS) {
            val rpmAt = (i + 0.5f) / SEGMENTS * RPM_MAX
            fill.color = when {
                i >= lit || off -> Theme.HIGH
                rpmAt >= 6500f -> Theme.ACCENT
                rpmAt >= 5500f -> Theme.WARN
                Eco.inEcoRpm(rpmAt, eco) -> Theme.OK
                else -> Theme.INFO
            }
            val x = left + i * (sw + gap)
            tmp.set(x, top, x + sw, top + barH)
            c.drawRoundRect(tmp, sw * 0.25f, sw * 0.25f, fill)
        }
    }

    // ---------------------------------------------------------------- Carro (Clássico)
    private fun drawCar(c: Canvas, cx: Float, cy: Float, carW: Float, h: Float) {
        val s = carW / 100f
        val carH = 36f * s
        val top = cy - carH / 2f - h * 0.02f
        val bmp = carBitmap
        if (bmp != null) {
            // Foto dentro de um cartão de cantos arredondados (a foto não tem fundo transparente).
            val dw = carW * 1.1f
            val dh = dw * bmp.height / bmp.width
            photoRect.set(cx - dw / 2, cy - dh / 2, cx + dw / 2, cy + dh / 2)
            clip.reset()
            clip.addRoundRect(photoRect, context.dp(16).toFloat(), context.dp(16).toFloat(), Path.Direction.CW)
            c.save()
            c.clipPath(clip)
            c.drawBitmap(bmp, null, photoRect, null)
            c.restore()
            drawHotspots(c)
        } else {
            c.save()
            c.translate(cx - carW / 2f, top)
            c.scale(s, s)

            fill.color = withAlpha(Theme.ACCENT, 70)
            tmp.set(8f, 30.5f, 92f, 32f)
            c.drawRoundRect(tmp, 0.8f, 0.8f, fill)

            fill.shader = bodyShader
            c.drawPath(carPath, fill)
            fill.shader = null
            line.color = withAlpha(Theme.TEXT, 90)
            line.strokeWidth = 0.35f
            c.drawPath(carPath, line)

            fill.color = 0xFF05080B.toInt()
            c.drawPath(windowPath, fill)

            fill.color = 0xFFFFE9A8.toInt()
            tmp.set(93f, 19.5f, 97.5f, 21.5f)
            c.drawRoundRect(tmp, 0.8f, 0.8f, fill)
            fill.color = Theme.ACCENT
            tmp.set(3.4f, 19f, 6f, 21f)
            c.drawRoundRect(tmp, 0.8f, 0.8f, fill)

            for (wx in WHEELS) {
                fill.color = Theme.BG
                c.drawCircle(wx, 27.5f, 8f, fill)
                fill.color = 0xFF05070A.toInt()
                c.drawCircle(wx, 27.5f, 6.6f, fill)
                fill.color = 0xFF3A424B.toInt()
                c.drawCircle(wx, 27.5f, 4.2f, fill)
                fill.color = Theme.ACCENT
                c.drawCircle(wx, 27.5f, 1.2f, fill)
            }
            c.restore()
        }
        // Consumo instantâneo logo abaixo do carro, com a barra verde, amarela e vermelha.
        val labelY = if (bmp != null) photoRect.bottom + h * 0.075f else top + carH + h * 0.09f
        drawEcoMeter(c, cx, labelY, width * 0.30f, minOf(context.sp(30f), h * 0.06f))
    }

    private fun hotspotX(hs: Hotspot): Float =
        photoRect.left + photoRect.width() * (if (facingLeft) 1f - hs.x else hs.x)

    private fun hotspotY(hs: Hotspot): Float = photoRect.top + photoRect.height() * hs.y

    /** Anéis sobre o motor, a bateria e o escapamento. Tocar abre o dado correspondente. */
    private fun drawHotspots(c: Canvas) {
        val ring = context.dp(12).toFloat()
        for (hs in Hotspot.values()) {
            val x = hotspotX(hs)
            val y = hotspotY(hs)
            fill.color = withAlpha(Theme.BG, 170)
            c.drawCircle(x, y, ring + context.dp(3), fill)
            line.color = Theme.ACCENT
            line.strokeWidth = context.dp(3).toFloat()
            c.drawCircle(x, y, ring, line)
            fill.color = Theme.ACCENT
            c.drawCircle(x, y, ring * 0.35f, fill)
            text.color = Theme.TEXT
            text.typeface = Theme.bodyMedium
            text.textAlign = Paint.Align.CENTER
            text.textSize = context.sp(Theme.MIN_SIZE)
            val tw = text.measureText(hs.title)
            // Bateria e Escapamento: rótulo acima do anel (longe do Motor). Os rótulos nunca saem da foto.
            val ty = if (hs == Hotspot.BATERIA || hs == Hotspot.ESCAPAMENTO) y - ring - context.dp(10) else y + ring + context.dp(6) + text.textSize
            val pad = context.dp(6)
            val lx = x.coerceIn(photoRect.left + tw / 2 + pad, photoRect.right - tw / 2 - pad)
            fill.color = withAlpha(Theme.BG, 200)
            tmp.set(lx - tw / 2 - pad, ty - text.textSize, lx + tw / 2 + pad, ty + context.dp(5))
            c.drawRoundRect(tmp, context.dp(8).toFloat(), context.dp(8).toFloat(), fill)
            c.drawText(hs.title, lx, ty, text)
        }
    }

    private fun hotspotAt(px: Float, py: Float): Hotspot? {
        if (layout != DashLayout.CLASSICO || carBitmap == null) return null
        val r = context.dp(36).toFloat()
        for (hs in Hotspot.values()) {
            val dx = px - hotspotX(hs)
            val dy = py - hotspotY(hs)
            if (dx * dx + dy * dy <= r * r) return hs
        }
        return null
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val hs = hotspotAt(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return hs != null
            MotionEvent.ACTION_UP -> if (hs != null) {
                performClick()
                onHotspot?.invoke(hs)
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    private val WHEELS = floatArrayOf(22f, 78f)

    // ---------------------------------------------------------------- Cartões
    private fun consCard(): Card {
        val l100 = t.litersPer100km
        val lph = t.litersPerHour
        return when {
            l100 != null -> Card("Consumo (${eco.unit.short})", Eco.fmtCons(eco.unit, l100), consColor(), "l100")
            lph != null -> Card("Consumo (L/h)", Eco.fmtLph(lph), Theme.TEXT, "lph")
            else -> Card("Consumo", "--", Theme.MUTED, null)
        }
    }

    private fun cards(): List<Card> {
        val tt = t
        val volt = tt.voltage
        return listOf(
            Card("Água (°C)", tt.coolant?.let { it.toInt().toString() } ?: "--", waterColor(tt.coolant), "coolant"),
            Card("Combustível (%)", tt.fuelLevel?.let { it.toInt().toString() } ?: "--", fuelColor(tt.fuelLevel), "fuelLevel"),
            Card("Bateria (V)", volt?.let { Eco.fmt1(it) } ?: "--", voltColor(volt), "voltage"),
            Card("Carga (%)", tt.load?.let { it.toInt().toString() } ?: "--", Theme.TEXT, "load"),
            Card("CO₂ (g/km)", Eco.fmtCo2(tt.co2GPerKm), Theme.TEXT, "co2"),
            consCard()
        )
    }

    /** Cartões do layout Economia: dados da viagem em andamento. */
    private fun cardsEconomy(): List<Card> {
        val tt = t
        val tr = trip
        val trip100 = tr?.litersPer100km
        return listOf(
            Card("Água (°C)", tt.coolant?.let { it.toInt().toString() } ?: "--", waterColor(tt.coolant), "coolant"),
            Card("Viagem (${eco.unit.short})", Eco.fmtCons(eco.unit, trip100), if (trip100 != null) levelColor(Eco.level(trip100, eco)) else Theme.MUTED, null),
            Card("Viagem CO₂ g/km", Eco.fmtCo2(tr?.co2GPerKm), Theme.TEXT, null),
            Card("Viagem (R$)", Eco.fmtMoney(tr?.cost).removePrefix("R$ "), Theme.TEXT, null),
            Card("Combustível (%)", tt.fuelLevel?.let { it.toInt().toString() } ?: "--", fuelColor(tt.fuelLevel), "fuelLevel"),
            Card("Bateria (V)", tt.voltage?.let { Eco.fmt1(it) } ?: "--", voltColor(tt.voltage), "voltage")
        )
    }

    private fun drawCards(c: Canvas, w: Float, h: Float, list: List<Card>) {
        val margin = context.dp(24).toFloat()
        val gap = context.dp(8).toFloat()
        val n = list.size
        val cw = (w - margin * 2 - gap * (n - 1)) / n
        val ch = maxOf(h * 0.2f, context.dp(88).toFloat())
        val top = h - ch - context.dp(16).toFloat()
        val pad = context.dp(12).toFloat()
        val radius = context.dp(16).toFloat()
        for ((i, card) in list.withIndex()) {
            val left = margin + i * (cw + gap)
            fill.color = Theme.SURFACE
            tmp.set(left, top, left + cw, top + ch)
            c.drawRoundRect(tmp, radius, radius, fill)

            put(c, card.label, left + pad, top + pad + context.sp(Theme.MIN_SIZE) * 0.85f, context.sp(Theme.MIN_SIZE), Theme.MUTED, Theme.bodyMedium, Paint.Align.LEFT)
            put(c, card.value, left + pad, top + ch - pad, minOf(context.sp(Theme.VALUE_SECONDARY), ch * 0.45f), card.color, Theme.numSemi, Paint.Align.LEFT)

            val key = card.key
            if (key != null) drawSpark(c, key, left + cw * 0.6f, top + ch * 0.45f, left + cw - pad, top + ch - pad)
        }
    }

    /** Mini gráfico dos últimos 60 s dentro do cartão. */
    private fun drawSpark(c: Canvas, key: String, l: Float, t: Float, r: Float, b: Float) {
        val count = LiveHistory.history.copyInto(key, buf)
        if (count < 2) return
        var lo = Float.POSITIVE_INFINITY
        var hi = Float.NEGATIVE_INFINITY
        for (k in 0 until count) {
            val v = buf[k]
            if (v.isNaN()) continue
            if (v < lo) lo = v
            if (v > hi) hi = v
        }
        if (lo > hi) return
        if (hi - lo < 1f) {
            lo -= 0.5f
            hi += 0.5f
        }
        spark.reset()
        var pen = false
        val total = buf.size - 1
        for (k in 0 until count) {
            val v = buf[k]
            if (v.isNaN()) {
                pen = false
                continue
            }
            val x = l + (r - l) * (k + (buf.size - count)) / total
            val y = b - (b - t) * (v - lo) / (hi - lo)
            if (pen) spark.lineTo(x, y) else spark.moveTo(x, y)
            pen = true
        }
        line.color = withAlpha(Theme.INFO, 200)
        line.strokeWidth = context.dp(2).toFloat()
        c.drawPath(spark, line)
    }
}
