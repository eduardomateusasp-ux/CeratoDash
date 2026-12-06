package br.com.ceratodash.data

/** Layouts do painel (a tela Layouts, na barra lateral, escolhe entre eles). O primeiro é o padrão. */
enum class DashLayout(val label: String, val desc: String) {
    CLASSICO("Clássico", "Conta-giros, velocímetro, foto do carro e seis indicadores. Tem os pontos interativos do carro."),
    ECONOMIA("Economia", "Foco em dirigir econômico: consumo grande com barra verde, amarela e vermelha, faixa verde no conta-giros e dados da viagem."),
    ESPORTIVO("Esportivo", "Velocidade gigante, luzes de troca de marcha em toda a largura e rotação e consumo nas laterais."),
    MINIMO("Mínimo", "Quatro números grandes e nada mais: velocidade, rotação, consumo e temperatura da água.")
}