package br.com.ceratodash.data

import br.com.ceratodash.obd.Telemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustoCombustivelTest {
    private class Store : TripStore {
        override fun insert(startMs: Long) = 1L
        override fun update(trip: Trip, ended: Boolean) {}
    }

    private fun viagem(preco: Double): Trip {
        var ultima: Trip? = null
        val rec = TripRecorder(Store(), price = { preco }) { if (it != null) ultima = it }
        val tel = Telemetry(rpm = 800f, speed = 100f, litersPerHour = 8f, co2GPerHour = 16800f)
        for (t in listOf(0L, 1000L, 2000L, 3000L)) rec.onSample(t, tel)
        for (i in 1..12) rec.onSample(3000L + i * 2000L, tel)
        return ultima!!
    }

    @Test
    fun custoDaViagemUsaOPrecoDoLitro() {
        // 8 L/h a 100 km/h por 24 s: 0,0533 L. A R$ 6,00 o litro: R$ 0,32, ou R$ 0,48 por km (8 L/100 km x 6).
        val v = viagem(6.0)
        assertEquals(0.32, v.cost!!, 0.01)
        assertEquals(0.48, v.costPerKm!!, 0.01)
    }

    @Test
    fun semPrecoNaoHaCusto() {
        val v = viagem(0.0)
        assertNull(v.cost)
        assertNull(v.costPerKm)
    }

    @Test
    fun formataDinheiro() {
        assertEquals("R$ 12,30", Eco.fmtMoney(12.3))
        assertEquals("R$ 0,48", Eco.fmtMoney(0.48))
        assertEquals("--", Eco.fmtMoney(null))
    }

    @Test
    fun combustivelBaixoAvisa() {
        val a = Alerts.evaluate(Telemetry(fuelLevel = 8f), AlertLimits())
        assertEquals(1, a.size)
        assertEquals(Level.ATENCAO, a[0].level)
        assertEquals("combustivel", a[0].key)
        assertTrue(a[0].message.contains("8%"))
    }

    @Test
    fun combustivelNormalOuSemDadoNaoAvisa() {
        assertTrue(Alerts.evaluate(Telemetry(fuelLevel = 10f), AlertLimits()).isEmpty())
        assertTrue(Alerts.evaluate(Telemetry(fuelLevel = 50f), AlertLimits()).isEmpty())
        assertTrue(Alerts.evaluate(Telemetry(), AlertLimits()).isEmpty())
    }

    @Test
    fun avisoDeCombustivelBaixoTemFraseFalada() {
        val a = Alerts.evaluate(Telemetry(fuelLevel = 5f), AlertLimits())[0]
        assertEquals("Atenção. Combustível baixo", a.spoken)
    }
}