package br.com.ceratodash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EcoTest {
    @Test
    fun padraoEKmPorLitro() {
        assertEquals(ConsUnit.KML, ConsUnit.values().first())
        assertEquals(ConsUnit.KML, EcoSettings().unit)
    }

    @Test
    fun formataConsumoNasTresUnidades() {
        // o carro faz 10 km com 1 L: 10,0 km/L, 0,100 L/km, 10,0 L/100 km
        assertEquals("10,0", Eco.fmtCons(ConsUnit.KML, 10f))
        assertEquals("0,100", Eco.fmtCons(ConsUnit.LKM, 10f))
        assertEquals("10,0", Eco.fmtCons(ConsUnit.L100, 10f))
        assertEquals("12,5", Eco.fmtCons(ConsUnit.KML, 8f))
        assertEquals("0,094", Eco.fmtCons(ConsUnit.LKM, 9.4f))
    }

    @Test
    fun semValorViraTraco() {
        assertEquals("--", Eco.fmtCons(ConsUnit.KML, null))
        assertEquals("--", Eco.fmtCons(ConsUnit.KML, 0f))
        assertEquals("--", Eco.fmtLph(null))
        assertEquals("--", Eco.fmtCo2(null))
    }

    @Test
    fun limitesNaUnidadeEscolhida() {
        assertEquals("12,5 km/L", Eco.fmtLimit(ConsUnit.KML, 8f))
        assertEquals("12,0 L/100km", Eco.fmtLimit(ConsUnit.L100, 12f))
    }

    @Test
    fun nivelDoConsumo() {
        val s = EcoSettings()
        assertEquals(EcoLevel.BOM, Eco.level(8f, s))
        assertEquals(EcoLevel.ATENCAO, Eco.level(10f, s))
        assertEquals(EcoLevel.ATENCAO, Eco.level(12f, s))
        assertEquals(EcoLevel.ALTO, Eco.level(13f, s))
    }

    @Test
    fun barraDeConsumo() {
        val s = EcoSettings()
        assertEquals(0f, Eco.barFraction(0f, s), 0.001f)
        assertEquals(1f, Eco.barFraction(19.2f, s), 0.001f)
        assertEquals(1f, Eco.barFraction(40f, s), 0.001f)
        assertEquals(8f / 19.2f, Eco.greenEnd(s), 0.001f)
        assertEquals(0.625f, Eco.yellowEnd(s), 0.001f)
    }

    @Test
    fun semFaixaNaoHaRotacaoEconomica() {
        val s = EcoSettings()
        assertFalse(s.hasBand)
        assertFalse(Eco.inEcoRpm(2000f, s))
    }

    @Test
    fun faixaVerdeIncluiAsPontas() {
        val s = EcoSettings(bestRpm = 2000, bandFrom = 1500, bandTo = 2500)
        assertTrue(s.hasBand)
        assertTrue(Eco.inEcoRpm(1500f, s))
        assertTrue(Eco.inEcoRpm(2500f, s))
        assertFalse(Eco.inEcoRpm(2501f, s))
        assertFalse(Eco.inEcoRpm(1499f, s))
        assertFalse(Eco.inEcoRpm(null, s))
    }
}