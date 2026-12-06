package br.com.ceratodash.data

import br.com.ceratodash.data.*
import br.com.ceratodash.obd.*
import br.com.ceratodash.service.*
import br.com.ceratodash.ui.*

import android.content.Context

/** Preferências guardadas só no aparelho (SharedPreferences). */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("ceratodash", Context.MODE_PRIVATE)

    fun adapter(c: Context): String? = sp(c).getString("addr", null)
    fun setAdapter(c: Context, addr: String) = sp(c).edit().putString("addr", addr).apply()

    /** Nome mostrado do adaptador escolhido (pode ser nulo) e como falar com ele. */
    fun adapterName(c: Context): String? = sp(c).getString("addrName", null)
    fun setAdapterName(c: Context, name: String?) = sp(c).edit().putString("addrName", name).apply()

    fun transport(c: Context): Transport =
        Transport.values().getOrElse(sp(c).getInt("transport", 0)) { Transport.AUTO }
    fun setTransport(c: Context, t: Transport) = sp(c).edit().putInt("transport", t.ordinal).apply()

    /** Unidade do consumo, ajuste (calibração) do consumo, rotação econômica, limites do consumo e layout do painel. */
    fun consUnit(c: Context): ConsUnit = ConsUnit.values().getOrElse(sp(c).getInt("consUnit", 0)) { ConsUnit.KML }
    fun setConsUnit(c: Context, u: ConsUnit) = sp(c).edit().putInt("consUnit", u.ordinal).apply()
    fun consCal(c: Context): Float = sp(c).getFloat("consCal", 1f)
    fun setConsCal(c: Context, v: Float) = sp(c).edit().putFloat("consCal", v).apply()
    /** Limites do consumo e unidade (a faixa do conta-giros vem de LiveEco.settings). */
    fun goodL100(c: Context): Float = sp(c).getFloat("consGood", 8f)
    fun badL100(c: Context): Float = sp(c).getFloat("consBad", 12f)
    /** Faixa econômica: automática (aprendida) por padrão, ou manual (rotação de referência e meia largura). */
    fun ecoManual(c: Context): Boolean = sp(c).getBoolean("ecoManual", false)
    fun setEcoManual(c: Context, v: Boolean) = sp(c).edit().putBoolean("ecoManual", v).apply()
    fun ecoRpm(c: Context): Int = sp(c).getInt("ecoRpm", 2000)
    fun setEcoRpm(c: Context, v: Int) = sp(c).edit().putInt("ecoRpm", v).apply()
    /** Dados do aprendizado da faixa econômica (texto), guardados só no aparelho. */
    fun ecoLearnData(c: Context): String? = sp(c).getString("ecoLearn", null)
    fun setEcoLearnData(c: Context, v: String?) = sp(c).edit().putString("ecoLearn", v).apply()
    fun setConsGood(c: Context, v: Float) = sp(c).edit().putFloat("consGood", v).apply()
    fun setConsBad(c: Context, v: Float) = sp(c).edit().putFloat("consBad", v).apply()
    fun layout(c: Context): DashLayout = DashLayout.values().getOrElse(sp(c).getInt("layout", 0)) { DashLayout.CLASSICO }
    fun setLayout(c: Context, l: DashLayout) = sp(c).edit().putInt("layout", l.ordinal).apply()

    /** Preço do litro (R$/L) informado pelo dono, para o custo das viagens. 0 = não informado. */
    fun fuelPrice(c: Context): Float = sp(c).getFloat("fuelPrice", 0f)
    fun setFuelPrice(c: Context, v: Float) = sp(c).edit().putFloat("fuelPrice", v).apply()

    fun fuel(c: Context): Fuel = Fuel.values().getOrElse(sp(c).getInt("fuel", 0)) { Fuel.GASOLINA }
    fun setFuel(c: Context, f: Fuel) = sp(c).edit().putInt("fuel", f.ordinal).apply()

    /** Sensores escolhidos para os gráficos da tela de Telemetria. */
    fun chartKeys(c: Context): List<String> =
        sp(c).getString("charts", "rpm,speed,coolant")!!.split(',').filter { it.isNotBlank() }

    fun setChartKeys(c: Context, keys: List<String>) =
        sp(c).edit().putString("charts", keys.joinToString(",")).apply()

    /** Limites de alerta (rotação máxima e temperatura crítica da água). */
    fun limits(c: Context): AlertLimits = AlertLimits(
        rpmMax = sp(c).getInt("rpmMax", 6500),
        waterDanger = sp(c).getInt("waterDanger", 108)
    )

    fun setRpmMax(c: Context, v: Int) = sp(c).edit().putInt("rpmMax", v).apply()
    fun setWaterDanger(c: Context, v: Int) = sp(c).edit().putInt("waterDanger", v).apply()

    /** Estilo de condução do treinador e limite de velocidade escolhido pelo motorista (sem GPS, o app não sabe o limite da via). */
    fun coachStyle(c: Context): DrivingStyle = DrivingStyle.values().getOrElse(sp(c).getInt("coachStyle", 1)) { DrivingStyle.EQUILIBRADA }
    fun setCoachStyle(c: Context, s: DrivingStyle) = sp(c).edit().putInt("coachStyle", s.ordinal).apply()
    fun speedMax(c: Context): Int = sp(c).getInt("speedMax", 110)
    fun setSpeedMax(c: Context, v: Int) = sp(c).edit().putInt("speedMax", v).apply()

    /** A frente do carro na foto aponta para a esquerda? Espelha a posição dos pontos interativos. A foto incluída no app tem a frente para a esquerda, por isso o padrão é sim. */
    fun carFacingLeft(c: Context): Boolean = sp(c).getBoolean("carLeft", true)
    fun setCarFacingLeft(c: Context, v: Boolean) = sp(c).edit().putBoolean("carLeft", v).apply()

    /** Voz nos alertas e nas dicas de condução. Desligadas por padrão. */
    fun voiceAlerts(c: Context): Boolean = sp(c).getBoolean("voiceAlerts", false)
    fun setVoiceAlerts(c: Context, v: Boolean) = sp(c).edit().putBoolean("voiceAlerts", v).apply()
    fun voiceCoach(c: Context): Boolean = sp(c).getBoolean("voiceCoach", false)
    fun setVoiceCoach(c: Context, v: Boolean) = sp(c).edit().putBoolean("voiceCoach", v).apply()

    /** Faixa reduzida do painel sobre outros apps (precisa da permissão de sobreposição). */
    fun overlay(c: Context): Boolean = sp(c).getBoolean("overlay", false)
    fun setOverlay(c: Context, v: Boolean) = sp(c).edit().putBoolean("overlay", v).apply()

    /** Iniciar a leitura junto com o sistema da central. Desligado por padrão. */
    fun autostart(c: Context): Boolean = sp(c).getBoolean("autostart", false)
    fun setAutostart(c: Context, on: Boolean) = sp(c).edit().putBoolean("autostart", on).apply()
}
