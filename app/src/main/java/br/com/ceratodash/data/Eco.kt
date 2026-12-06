package br.com.ceratodash.data

import java.util.Locale

/**
 * Unidade em que o consumo é mostrado. O padrão é km/L, o jeito brasileiro de calcular (pedido do dono).
 * L/km e L/100 km (a do computador de bordo do carro) ficam como opções. A ordem importa: o primeiro é o padrão.
 */
enum class ConsUnit(val label: String, val short: String) {
    KML("km/L", "km/L"),
    LKM("L/km", "L/km"),
    L100("L/100 km", "L/100km")
}

/**
 * Ajustes da parte de economia: a faixa verde do conta-giros e os limites do consumo instantâneo.
 *
 * A faixa verde (bandFrom a bandTo, com bestRpm de referência) NÃO vem de manual: não existe rotação econômica publicada
 * para o Cerato 1.6 automático de 4 marchas. Ela vem de duas origens, ambas no seu carro: aprendida (EcoLearner, a
 * rotação onde o seu carro gastou menos por km em condução estável) ou definida manualmente. Sem nenhuma das duas,
 * fica nula e o painel não desenha faixa nenhuma. Os limites do consumo são pontos de partida ajustáveis.
 */
data class EcoSettings(
    val bestRpm: Int? = null,
    val bandFrom: Int? = null,
    val bandTo: Int? = null,
    /** Consumo bom (guardado em L/100 km, que equivale a 12,5 km/L): até este valor a barra fica verde. */
    val goodL100: Float = 8f,
    /** Consumo de atenção (12 L/100 km, que equivale a cerca de 8,3 km/L): até este valor fica amarelo; acima, vermelho. */
    val badL100: Float = 12f,
    val unit: ConsUnit = ConsUnit.KML,
    /** Progresso do aprendizado (km medidos e km necessários), para o painel mostrar enquanto não há faixa. */
    val learnedKm: Float = 0f,
    val learnNeedKm: Float = 0f
) {
    val hasBand: Boolean get() = bestRpm != null && bandFrom != null && bandTo != null
}
enum class EcoLevel { BOM, ATENCAO, ALTO }

object Eco {
    fun level(l100: Float, s: EcoSettings): EcoLevel = when {
        l100 <= s.goodL100 -> EcoLevel.BOM
        l100 <= s.badL100 -> EcoLevel.ATENCAO
        else -> EcoLevel.ALTO
    }

    fun inEcoRpm(rpm: Float?, s: EcoSettings): Boolean {
        val from = s.bandFrom ?: return false
        val to = s.bandTo ?: return false
        return rpm != null && rpm >= from && rpm <= to
    }

    /** Posição (0 a 1) do marcador na barra de consumo. A barra vai de 0 até 1,6 vez o limite de atenção. */
    fun barFraction(l100: Float, s: EcoSettings): Float = (l100 / (s.badL100 * 1.6f)).coerceIn(0f, 1f)

    /** Fim do trecho verde e do trecho amarelo na barra, como fração de 0 a 1. */
    fun greenEnd(s: EcoSettings): Float = (s.goodL100 / (s.badL100 * 1.6f)).coerceIn(0f, 1f)
    fun yellowEnd(s: EcoSettings): Float = (1f / 1.6f)

    private fun comma(v: Float, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", v).replace('.', ',')

    /** Consumo na unidade escolhida (sem a unidade no texto). Nulo vira "--". */
    fun fmtCons(unit: ConsUnit, l100: Float?): String = when {
        l100 == null || l100 <= 0f -> "--"
        unit == ConsUnit.LKM -> comma(l100 / 100f, 3)
        unit == ConsUnit.L100 -> comma(l100, 1)
        else -> comma(100f / l100, 1)
    }

    fun fmtLph(lph: Float?): String = if (lph == null) "--" else comma(lph, 1)

    fun fmtCo2(gPerKm: Float?): String = if (gPerKm == null) "--" else gPerKm.toInt().toString()

    fun fmt1(v: Float): String = comma(v, 1)

    /** Dinheiro em reais, por exemplo R$ 12,34. Nulo vira "--". */
    fun fmtMoney(v: Double?): String =
        if (v == null) "--" else "R$ " + String.format(Locale.US, "%.2f", v).replace('.', ',')

    /** Limite de consumo (guardado em L/100 km) na unidade escolhida, com a unidade. */
    fun fmtLimit(unit: ConsUnit, l100: Float): String = fmtCons(unit, l100) + " " + unit.short
}
