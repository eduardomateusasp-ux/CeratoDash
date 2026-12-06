package br.com.ceratodash.data

import br.com.ceratodash.obd.Telemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsumoCondutaViagemTest {
    private fun run(c: DrivingCoach, to: Long, f: (Long) -> Telemetry) {
        var t = 0L
        while (t <= to) {
            c.onSample(t, f(t))
            t += 500
        }
    }

    private fun tel(l100: Float?) = Telemetry(speed = 60f, rpm = 2000f, throttle = 15f, coolant = 90f, load = 30f, litersPer100km = l100)

    @Test
    fun consumoAltoGeraEventoUmaVez() {
        val c = DrivingCoach()
        run(c, 6000) { tel(15f) }
        assertEquals(1, c.snapshot(0).counts[DriveEvent.CONSUMO.ordinal])
    }

    @Test
    fun consumoNormalNaoGeraEvento() {
        val c = DrivingCoach()
        run(c, 10000) { tel(8f) }
        assertEquals(0, c.snapshot(0).counts[DriveEvent.CONSUMO.ordinal])
    }

    @Test
    fun semConsumoNaoGeraEvento() {
        val c = DrivingCoach()
        run(c, 10000) { tel(null) }
        assertEquals(0, c.snapshot(0).events)
    }

    @Test
    fun limiteDeConsumoEConfiguravel() {
        val c = DrivingCoach()
        c.consumptionHigh = 20f
        run(c, 10000) { tel(15f) }
        assertEquals(0, c.snapshot(0).counts[DriveEvent.CONSUMO.ordinal])
    }

    @Test
    fun textoDoIdealSegueAUnidade() {
        val p = DrivingStyle.EQUILIBRADA.profile
        assertTrue(DriveEvent.CONSUMO.ideal(p, 110, 12f, ConsUnit.KML).contains("acima de 8,3 km/L"))
        assertTrue(DriveEvent.CONSUMO.ideal(p, 110, 12f, ConsUnit.L100).contains("abaixo de 12,0 L/100km"))
    }

    private class Store : TripStore {
        override fun insert(startMs: Long) = 1L
        override fun update(trip: Trip, ended: Boolean) {}
    }

    @Test
    fun viagemCalculaConsumoECo2() {
        var ultima: Trip? = null
        val rec = TripRecorder(Store()) { if (it != null) ultima = it }
        val tel = Telemetry(rpm = 800f, speed = 100f, litersPerHour = 8f, co2GPerHour = 16800f)
        for (t in listOf(0L, 1000L, 2000L, 3000L)) rec.onSample(t, tel)
        for (i in 1..12) rec.onSample(3000L + i * 2000L, tel)
        val trip = ultima!!
        // 8 L/h a 100 km/h = 8 L/100 km = 12,5 km/L
        assertEquals(8.0f, trip.litersPer100km!!, 0.05f)
        assertEquals(12.5f, trip.kmPerLiter!!, 0.05f)
        assertEquals(168f, trip.co2GPerKm!!, 1f)
    }

    @Test
    fun viagemSemConsumoNaoTemMedia() {
        var ultima: Trip? = null
        val rec = TripRecorder(Store()) { if (it != null) ultima = it }
        val tel = Telemetry(rpm = 800f, speed = 100f)
        for (t in listOf(0L, 1000L, 2000L, 3000L)) rec.onSample(t, tel)
        for (i in 1..12) rec.onSample(3000L + i * 2000L, tel)
        assertNull(ultima!!.litersPer100km)
        assertNull(ultima!!.co2GPerKm)
    }

    @Test
    fun pontoDoEscapamentoMostraCo2() {
        val l = Hotspots.lines(Hotspot.ESCAPAMENTO, Telemetry(co2GPerKm = 193f), AlertLimits()).toMap()
        assertEquals("193 g/km", l["CO₂ estimado (pelo consumo)"])
    }
}