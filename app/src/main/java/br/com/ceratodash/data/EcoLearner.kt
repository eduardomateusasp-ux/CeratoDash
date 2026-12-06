package br.com.ceratodash.data

import android.content.Context
import br.com.ceratodash.obd.Telemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

/** Faixa de rotação onde o carro gastou menos combustível por km, medida na condução estável. */
data class LearnedBand(val bestRpm: Int, val from: Int, val to: Int, val bestL100: Float, val km: Double)

/**
 * Descobre a rotação mais econômica DO SEU CARRO, porque não existe número publicado para o Cerato 1.6 automático.
 *
 * Em trechos estáveis (velocidade acima de 30 km/h, variando até 3 km/h por segundo), soma combustível e distância
 * em faixas de 200 rpm (de 1000 a 4000). Com pelo menos 3 faixas com 1,5 km cada e 12 km no total, a melhor faixa é a
 * de menor consumo por km, e a faixa verde é o conjunto contínuo de faixas até 6% acima do melhor.
 *
 * Limites honestos: o consumo é estimado (veja Consumption), então o formato da curva por rotação depende dessa
 * estimativa. Mas o ajuste (calibração) multiplica todas as faixas igual e NÃO muda qual é a melhor. Em carro automático
 * a rotação em velocidade constante depende da marcha escolhida pelo câmbio, então o aprendizado reflete o seu uso.
 */
class EcoLearner {
    companion object {
        const val BIN_W = 200
        const val MIN_RPM = 1000
        const val MAX_RPM = 4000
        const val MIN_BIN_KM = 1.5
        const val MIN_TOTAL_KM = 12.0
        const val MIN_BINS = 3
        const val TOLERANCE = 1.06
        const val STEADY_KMH_PER_S = 3f
        const val MIN_SPEED = 30f
        private const val N = (MAX_RPM - MIN_RPM) / BIN_W
    }

    private val fuel = DoubleArray(N)
    private val km = DoubleArray(N)
    private val ringT = ArrayList<Long>()
    private val ringV = ArrayList<Float>()
    private var last = -1L

    @Synchronized
    fun onSample(now: Long, t: Telemetry) {
        val rpm = t.rpm
        val speed = t.speed
        val lph = t.litersPerHour
        if (rpm == null || speed == null || lph == null) {
            ringT.clear()
            ringV.clear()
            last = -1L
            return
        }
        ringT.add(now)
        ringV.add(speed)
        while (ringT.isNotEmpty() && ringT[0] < now - 4000L) {
            ringT.removeAt(0)
            ringV.removeAt(0)
        }
        val dt = if (last < 0) 0L else minOf(now - last, 2000L)
        last = now
        // amostra de pelo menos 1,4 s atrás, a mais recente que satisfaça isso
        var refIdx = -1
        for (i in ringT.indices) if (now - ringT[i] >= 1400L) refIdx = i
        if (refIdx < 0 || dt == 0L || speed < MIN_SPEED) return
        val rate = abs(speed - ringV[refIdx]) / ((now - ringT[refIdx]) / 1000f)
        if (rate > STEADY_KMH_PER_S) return
        val bin = (rpm.toInt() - MIN_RPM) / BIN_W
        if (rpm < MIN_RPM || bin !in 0 until N) return
        fuel[bin] += lph * dt / 3_600_000.0
        km[bin] += speed * dt / 3_600_000.0
    }

    @Synchronized
    fun totalKm(): Double = km.sum()

    /** A faixa aprendida, ou nula se ainda não há dados suficientes. */
    @Synchronized
    fun result(): LearnedBand? {
        val valid = BooleanArray(N) { km[it] >= MIN_BIN_KM }
        if (valid.count { it } < MIN_BINS || totalKm() < MIN_TOTAL_KM) return null
        val l100 = DoubleArray(N) { if (valid[it]) fuel[it] / km[it] * 100.0 else Double.NaN }
        var best = -1
        for (i in 0 until N) if (valid[i] && (best < 0 || l100[i] < l100[best])) best = i
        if (best < 0) return null
        var lo = best
        var hi = best
        while (lo - 1 >= 0 && valid[lo - 1] && l100[lo - 1] <= l100[best] * TOLERANCE) lo--
        while (hi + 1 < N && valid[hi + 1] && l100[hi + 1] <= l100[best] * TOLERANCE) hi++
        return LearnedBand(
            bestRpm = MIN_RPM + best * BIN_W + BIN_W / 2,
            from = MIN_RPM + lo * BIN_W,
            to = MIN_RPM + (hi + 1) * BIN_W,
            bestL100 = l100[best].toFloat(),
            km = totalKm()
        )
    }

    @Synchronized
    fun reset() {
        fuel.fill(0.0)
        km.fill(0.0)
        ringT.clear()
        ringV.clear()
        last = -1L
    }

    /** Texto para guardar (índice:litros:km, separados por ponto e vírgula). */
    @Synchronized
    fun export(): String = (0 until N).filter { km[it] > 0.0 }.joinToString(";") { "$it:${fuel[it]}:${km[it]}" }

    @Synchronized
    fun import(data: String?) {
        reset()
        if (data.isNullOrBlank()) return
        for (part in data.split(';')) {
            val f = part.split(':')
            if (f.size != 3) continue
            val i = f[0].toIntOrNull() ?: continue
            val fl = f[1].toDoubleOrNull() ?: continue
            val k = f[2].toDoubleOrNull() ?: continue
            if (i in 0 until N) {
                fuel[i] = fl
                km[i] = k
            }
        }
    }
}

/** Aprendizado único do app, alimentado pelo serviço. */
object LiveEco {
    val learner = EcoLearner()

    /** Muda quando a faixa aprendida muda, para a tela atualizar o conta-giros. */
    val band = MutableStateFlow<LearnedBand?>(null)
    val km = MutableStateFlow(0f)

    @Volatile private var loaded = false

    /** Carrega o aprendizado guardado, uma vez só (a tela e o serviço chamam; recarregar apagaria dados ainda não salvos). */
    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        learner.import(Prefs.ecoLearnData(ctx))
        publish()
    }

    fun save(ctx: Context) = Prefs.setEcoLearnData(ctx, learner.export())

    fun reset(ctx: Context) {
        loaded = true
        learner.reset()
        Prefs.setEcoLearnData(ctx, null)
        publish()
    }

    fun publish() {
        band.value = learner.result()
        km.value = learner.totalKm().toFloat()
    }

    /** Ajustes de economia para a tela: faixa manual (se escolhida), senão a aprendida, senão nenhuma. */
    fun settings(ctx: Context): EcoSettings {
        val unit = Prefs.consUnit(ctx)
        val good = Prefs.goodL100(ctx)
        val bad = Prefs.badL100(ctx)
        if (Prefs.ecoManual(ctx)) {
            val r = Prefs.ecoRpm(ctx)
            return EcoSettings(r, r - 500, r + 500, good, bad, unit, km.value, EcoLearner.MIN_TOTAL_KM.toFloat())
        }
        val b = band.value
        return EcoSettings(b?.bestRpm, b?.from, b?.to, good, bad, unit, km.value, EcoLearner.MIN_TOTAL_KM.toFloat())
    }
}
