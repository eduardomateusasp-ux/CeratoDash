package br.com.ceratodash.obd

/**
 * Consumo instantâneo estimado, em duas etapas:
 *
 * 1. Fluxo de ar (g/s):
 *    - Se o carro responde o fluxo de ar (MAF), usa esse valor.
 *    - Se não responde (o motor 1.6 do Cerato dessa geração provavelmente usa o sensor de pressão do coletor),
 *      estima pelo método velocidade-densidade: ar = eficiência volumétrica x densidade do ar no coletor x
 *      cilindrada x rotação / 2. Densidade = pressão / (287 x temperatura em kelvin).
 * 2. Combustível = ar / relação ar-combustível, depois multiplicado pelo ajuste (calibração) do dono.
 *
 * É UMA ESTIMATIVA. A eficiência volumétrica (0,85) é uma suposição e muda com a rotação e a carga, e a estimativa
 * não percebe o corte de injeção em desaceleração (superestima ali). O ajuste em Ajustes serve para acertar a
 * média com o abastecimento real. Sem os sensores necessários, o consumo fica nulo ("--"): nada é inventado.
 */
object Consumption {
    /** Cilindrada do Kia Cerato 1.6 (1591 cm³), em litros. */
    const val DISPLACEMENT_L = 1.591f

    /** Eficiência volumétrica assumida. Suposição; o ajuste do dono corrige a média. */
    const val VOLUMETRIC_EFFICIENCY = 0.85f

    private const val R_AIR = 287f

    /** Fluxo de ar em g/s e de onde veio ("MAF" ou "MAP"), ou nulo se não há como calcular. */
    fun airFlow(t: Telemetry): Pair<Float, String>? {
        t.maf?.let { return it to "MAF" }
        val map = t.map
        val iat = t.intake
        val rpm = t.rpm
        if (map != null && iat != null && rpm != null && rpm > 0f) {
            val density = map * 1000f / (R_AIR * (iat + 273.15f)) // kg/m³
            val kgPerS = VOLUMETRIC_EFFICIENCY * density * (DISPLACEMENT_L / 1000f) * rpm / 120f
            return kgPerS * 1000f to "MAP"
        }
        return null
    }

    fun apply(t: Telemetry, fuel: Fuel, calibration: Float = 1f): Telemetry {
        val (air, source) = airFlow(t) ?: return t.copy(
            litersPerHour = null, kmPerLiter = null, litersPer100km = null,
            co2GPerKm = null, co2GPerHour = null, consSource = null
        )
        val fuelGramsPerS = air / fuel.afr * calibration
        val lph = fuelGramsPerS * 3600f / fuel.density
        val speed = t.speed ?: 0f
        val moving = speed > 3f && lph > 0.01f
        val co2PerHour = lph * fuel.co2PerLiterG
        return t.copy(
            litersPerHour = lph,
            kmPerLiter = if (moving) speed / lph else null,
            litersPer100km = if (moving) lph / speed * 100f else null,
            co2GPerHour = co2PerHour,
            co2GPerKm = if (moving) co2PerHour / speed else null,
            consSource = source
        )
    }
}
