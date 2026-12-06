package br.com.ceratodash.data

import br.com.ceratodash.obd.Telemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcoLearnerTest {

    /** Alimenta o aprendiz a cada 500 ms, em condução estável. Devolve o instante seguinte. */
    private fun feed(l: EcoLearner, start: Long, seconds: Int, speed: Float, rpm: Float, lph: Float?): Long {
        var now = start
        repeat(seconds * 2) {
            l.onSample(now, Telemetry(rpm = rpm, speed = speed, litersPerHour = lph))
            now += 500
        }
        return now
    }

    /** 4 faixas de 3,5 km a 60 km/h (210 s cada): 2100 rpm = 7,0 L/100, 2300 = 7,17, 3000 = 10, 1500 = 9. */
    private fun cenario(l: EcoLearner, fator: Float = 1f) {
        var t = 0L
        t = feed(l, t, 210, 60f, 2100f, 4.2f * fator)
        t = feed(l, t, 210, 60f, 2300f, 4.3f * fator)
        t = feed(l, t, 210, 60f, 3000f, 6.0f * fator)
        feed(l, t, 210, 60f, 1500f, 5.4f * fator)
    }

    @Test
    fun semDadosNaoHaFaixa() {
        assertNull(EcoLearner().result())
    }

    @Test
    fun descobreAFaixaOndeOCarroGastouMenos() {
        val l = EcoLearner()
        cenario(l)
        val r = l.result()
        assertNotNull(r)
        assertEquals(2100, r!!.bestRpm)
        assertEquals(2000, r.from)
        assertEquals(2400, r.to) // inclui a faixa de 2300 (7,17 é até 6% acima de 7,0)
        assertEquals(7.0f, r.bestL100, 0.1f)
    }

    @Test
    fun oAjusteDoConsumoNaoMudaQualEAMelhor() {
        val a = EcoLearner()
        val b = EcoLearner()
        cenario(a, 1f)
        cenario(b, 1.3f)
        assertEquals(a.result()!!.bestRpm, b.result()!!.bestRpm)
        assertEquals(a.result()!!.from, b.result()!!.from)
        assertEquals(a.result()!!.to, b.result()!!.to)
    }

    @Test
    fun aceleracaoNaoConta() {
        val l = EcoLearner()
        var now = 0L
        for (i in 0 until 30) {
            // 10 km/h por segundo: não é condução estável
            l.onSample(now, Telemetry(rpm = 2500f, speed = 30f + 5f * i, litersPerHour = 8f))
            now += 500
        }
        assertEquals(0.0, l.totalKm(), 1e-9)
    }

    @Test
    fun devagarNaoConta() {
        val l = EcoLearner()
        feed(l, 0, 120, 20f, 1800f, 3f)
        assertEquals(0.0, l.totalKm(), 1e-9)
    }

    @Test
    fun semConsumoNaoConta() {
        val l = EcoLearner()
        feed(l, 0, 120, 60f, 2000f, null)
        assertEquals(0.0, l.totalKm(), 1e-9)
    }

    @Test
    fun poucasFaixasNaoBastam() {
        val l = EcoLearner()
        var t = feed(l, 0, 420, 60f, 2100f, 4.2f)
        feed(l, t, 420, 60f, 2300f, 4.3f)
        assertTrue(l.totalKm() > EcoLearner.MIN_TOTAL_KM)
        assertNull(l.result()) // só 2 faixas com dados
    }

    @Test
    fun guardaERecupera() {
        val l = EcoLearner()
        cenario(l)
        val copia = EcoLearner()
        copia.import(l.export())
        assertEquals(l.result()!!.bestRpm, copia.result()!!.bestRpm)
        assertEquals(l.totalKm(), copia.totalKm(), 1e-6)
    }

    @Test
    fun zerarApagaTudo() {
        val l = EcoLearner()
        cenario(l)
        l.reset()
        assertEquals(0.0, l.totalKm(), 1e-9)
        assertNull(l.result())
    }

    @Test
    fun dadosGuardadosInvalidosSaoIgnorados() {
        val l = EcoLearner()
        l.import("lixo;1:2;x:y:z;5:1.0:5.0;999:1:1")
        assertEquals(5.0, l.totalKm(), 1e-9)
    }
}