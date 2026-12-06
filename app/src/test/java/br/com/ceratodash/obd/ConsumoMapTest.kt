package br.com.ceratodash.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ConsumoMapTest {

    @Test
    fun comMafUsaOMaf() {
        val r = Consumption.apply(Telemetry(maf = 10f, speed = 60f, map = 40f, intake = 30f, rpm = 2000f), Fuel.GASOLINA)
        assertEquals("MAF", r.consSource)
        assertEquals(3.5556f, r.litersPerHour!!, 0.001f)
    }

    @Test
    fun semMafEstimaPelaPressaoDoColetor() {
        // marcha lenta: 35 kPa, 30 °C, 800 rpm
        val r = Consumption.apply(Telemetry(map = 35f, intake = 30f, rpm = 800f, speed = 0f), Fuel.GASOLINA)
        assertEquals("MAP", r.consSource)
        assertEquals(1.29f, r.litersPerHour!!, 0.03f)
        assertNull(r.litersPer100km) // parado: sem L/100 km
        assertNull(r.co2GPerKm)
        assertNotNull(r.co2GPerHour)
    }

    @Test
    fun andandoCalculaConsumoPorKm() {
        // 60 kPa, 30 °C, 2000 rpm a 60 km/h
        val r = Consumption.apply(Telemetry(map = 60f, intake = 30f, rpm = 2000f, speed = 60f), Fuel.GASOLINA)
        assertEquals(5.53f, r.litersPerHour!!, 0.1f)
        assertEquals(9.21f, r.litersPer100km!!, 0.15f)
        assertEquals(10.86f, r.kmPerLiter!!, 0.2f)
        // CO2: 5,53 L/h x 2100 g/L / 60 km/h
        assertEquals(193f, r.co2GPerKm!!, 4f)
    }

    @Test
    fun semOsSensoresNaoInventaConsumo() {
        val r = Consumption.apply(Telemetry(speed = 80f, rpm = 2000f), Fuel.GASOLINA)
        assertNull(r.litersPerHour)
        assertNull(r.litersPer100km)
        assertNull(r.co2GPerKm)
        assertNull(r.consSource)
    }

    @Test
    fun pressaoSemTemperaturaDeAdmissaoNaoEstima() {
        assertNull(Consumption.apply(Telemetry(map = 50f, rpm = 2000f, speed = 50f), Fuel.GASOLINA).litersPerHour)
    }

    @Test
    fun rotacaoZeroNaoEstima() {
        assertNull(Consumption.apply(Telemetry(map = 50f, intake = 30f, rpm = 0f, speed = 0f), Fuel.GASOLINA).litersPerHour)
    }

    @Test
    fun ajusteDoDonoMultiplicaOConsumo() {
        val base = Consumption.apply(Telemetry(map = 60f, intake = 30f, rpm = 2000f, speed = 60f), Fuel.GASOLINA)
        val ajustado = Consumption.apply(Telemetry(map = 60f, intake = 30f, rpm = 2000f, speed = 60f), Fuel.GASOLINA, 1.1f)
        assertEquals(base.litersPerHour!! * 1.1f, ajustado.litersPerHour!!, 0.001f)
        assertEquals(base.litersPer100km!! * 1.1f, ajustado.litersPer100km!!, 0.01f)
    }

    @Test
    fun etanolTemOutroFatorDeCo2() {
        val g = Consumption.apply(Telemetry(maf = 10f, speed = 60f), Fuel.GASOLINA)
        val e = Consumption.apply(Telemetry(maf = 10f, speed = 60f), Fuel.ETANOL)
        // mesmo ar: o etanol gasta mais litros, mas emite menos CO2 por litro
        assertEquals(true, e.litersPerHour!! > g.litersPerHour!!)
        assertEquals(Fuel.ETANOL.co2PerLiterG * e.litersPerHour!!, e.co2GPerHour!!, 0.5f)
    }
}