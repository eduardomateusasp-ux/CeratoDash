# CeratoDash

Painel de telemetria OBDII para a central multimídia Android do Kia Cerato 2010/2011 SX2 1.6 automático. Lê o carro por um adaptador ELM327 Bluetooth e mostra rotação, velocidade, temperaturas, bateria, carga, borboleta e consumo estimado, com gráficos, diagnóstico, viagens e um treinador de condução. Funciona 100% sem internet.

**Estado: versão 0.10.0.** No primeiro teste no carro (relato do dono), o app conectou por Bluetooth clássico, respondeu bem, ficou leve, sem travar, e mostrou informações corretas. O resto ainda não foi testado no carro. Os testes automáticos (128) rodam com um adaptador simulado. Veja `docs/PRD.md` para o que está feito e o que falta, e `docs/testes-no-carro.md` para o roteiro único de testes.

## Telas
Painel, Telemetria, Condução, Diagnóstico, Viagens, Mapas e Ajustes, numa barra lateral. Alertas visuais no topo (com voz opcional), dicas de condução e foto do carro com pontos interativos (motor, bateria e escapamento).

## Como gerar o APK

### Opção A: pelo GitHub (não precisa instalar nada)
1. Envie esta pasta para um repositório no GitHub (no VSCode: Source Control, Publish to GitHub).
2. Na aba Actions, abra a execução mais recente de "Gerar APK" (ele roda sozinho a cada envio) ou clique em Run workflow.
3. Quando terminar, role até Artifacts, baixe `CeratoDash-apk` e extraia o `app-release.apk` do zip.
4. A etapa de testes roda antes. Se ela falhar, o APK ainda é gerado, e os erros aparecem como anotações na página da execução.

### Opção B: no seu computador
Requisitos: JDK 17, Android SDK (variável `ANDROID_HOME`) e Gradle 8.9 ou mais novo.

    gradle assembleRelease

O APK sai em `app/build/outputs/apk/release/app-release.apk`. Para rodar os testes: `gradle testDebugUnitTest`.

### Assinatura
Sem configuração, o APK sai assinado com a chave de debug, o que basta para instalar por pendrive. Para assinar com a sua própria keystore (guardada fora do repositório e lida dos GitHub Secrets), siga `docs/assinatura-do-apk.md`. Atenção: ao trocar da chave de debug para a sua, desinstale a versão antiga na central antes (uma vez só).

## Como instalar na central
1. Copie o `.apk` para um pendrive e ligue na entrada USB da central.
2. No gerenciador de arquivos da central, toque no APK e instale. Se pedir, permita instalar de fontes desconhecidas.
3. Se já havia uma versão instalada com outra assinatura, desinstale antes.

## Como escolher o adaptador

### Adaptador Bluetooth LE (BLE), o caso mais comum nos adaptadores novos
Adaptadores só BLE **não aparecem** na lista de pareados do Bluetooth da central, então não adianta tentar parear por lá. Use a busca do próprio app:
1. O adaptador só aceita um aparelho: desligue o Bluetooth do celular e feche o Car Scanner.
2. Ligue o adaptador no carro, com a ignição ligada.
3. No CeratoDash: Ajustes, Buscar adaptador (BLE). Aceite a permissão de localização (o Android exige para varrer BLE; o app não usa GPS).
4. Toque no seu adaptador na lista. O app guarda que ele é BLE e conecta.
5. Se a busca não achar nada, use Digitar endereço: escreva o endereço do adaptador (AA:BB:CC:DD:EE:FF), que aparece nas informações do aparelho Bluetooth no celular, e escolha Bluetooth LE.

Se aparecer `Esta central não tem Bluetooth LE`, a central só tem Bluetooth clássico e não consegue falar com esse adaptador. Nesse caso é preciso um adaptador ELM327 Bluetooth clássico.

### Adaptador Bluetooth clássico
1. No Bluetooth da central, pareie o adaptador OBDII (normalmente aparece como "OBDII" ou "OBD2"; a senha costuma ser 1234 ou 0000).
2. O adaptador só aceita um aparelho por vez. Feche o Car Scanner e desligue o Bluetooth do celular.
3. Abra o CeratoDash, vá em Ajustes, Escolher entre pareados, e toque no adaptador.
4. Com a ignição ligada (ou o motor ligado), o status muda para Conectado e o painel começa a mostrar os dados. Se o carro não responder a um sensor, o painel mostra "--".

## Como trocar a foto do carro
- **Pelo app (sem gerar APK):** Ajustes, Foto do carro, Escolher foto. Use uma imagem em vista lateral. A foto fica só no aparelho. Se a frente do carro na foto apontar para a direita, troque a opção "Frente do carro na foto" para que os pontos fiquem no lugar certo. "Voltar à foto padrão" desfaz.
- **Pelo projeto:** troque `app/src/main/res/drawable-nodpi/car_photo.jpg` (ou use `car_photo.png`, apagando o `.jpg`) e gere o APK de novo.
- A foto padrão é um Kia Cerato 1.6 SX 2010 do Wikimedia Commons, licença CC BY-SA 2.0. Créditos em `docs/licencas/foto-do-carro.md`.
- A foto não precisa de fundo transparente: ela aparece num cartão de cantos arredondados.

## Voz nos alertas
Em Ajustes, Voz: ligue a voz nos alertas e, separadamente, nas dicas de condução. Use Testar voz. Precisa de uma voz em português instalada na central (o app avisa se não houver). Desligada por padrão.

## Faixa sobre o Maps e o Waze
Em Ajustes, Mapas: ligue a faixa para ver rotação, velocidade e água sobre o mapa. Ela precisa da permissão Sobrepor outros apps, que a central pode não oferecer. Se não oferecer, o app só abre o mapa e continua lendo em segundo plano. Desligada por padrão.

## Consumo, emissão e economia
- **Unidade: km/L** (o jeito brasileiro: o carro faz 10 km com 1 L = 10,0 km/L). L/km e L/100 km ficam como opções em Ajustes, Consumo e economia.
- **De onde vem o consumo:** se o carro responde o fluxo de ar (MAF), usa esse valor. Se não responde (o 1.6 do Cerato dessa geração provavelmente usa o sensor de pressão do coletor), o app **estima** pela pressão do coletor, temperatura de admissão e rotação. É uma estimativa, com uma suposição de eficiência volumétrica e sem perceber o corte de injeção em desaceleração. Por isso existe o **ajuste do consumo** (em porcentagem): compare o consumo da viagem com o abastecimento real e acerte. Sem os sensores, o consumo fica `--`.
- **Consumo instantâneo:** barra verde, amarela e vermelha no painel (verde até 12,5 km/L e amarelo até cerca de 8,3 km/L, pontos de partida seus, não da Kia).
- **Consumo da viagem:** em Telemetria (viagem atual) e em Viagens (cada viagem), com o CO₂ médio.
- **Custo da viagem:** em Ajustes, Consumo e economia, toque em **Digitar preço do litro** (quanto você pagou no último abastecimento). Cada viagem passa a mostrar o custo em reais e por km (litros estimados x preço). Sem o preço, mostra `--`.
- **Nível de combustível:** o painel mostra o nível se o carro responder esse sensor (nem todo carro responde; sem resposta, `--`), e avisa com combustível abaixo de 10%.
- **Emissão:** CO₂ **estimado** a partir do combustível (cerca de 2,1 kg por litro de gasolina brasileira e 1,5 kg por litro de etanol, valores aproximados). O OBD não mede CO nem NOx.
- **Faixa verde no conta-giros:** **não existe** rotação econômica publicada para o Cerato 1.6 automático de 4 marchas (nem no manual nem em testes que achei). Por isso o app **aprende no seu carro**: em trechos estáveis acima de 30 km/h, registra o consumo por faixa de rotação e, depois de cerca de 12 km, pinta de verde onde o seu carro gastou menos. Até lá o painel mostra o progresso. Você também pode definir uma faixa manual em Ajustes.

## Layouts do painel
A aba **Layouts** escolhe entre Clássico (com foto e pontos), Economia (consumo grande e dados da viagem), Esportivo (velocidade gigante e luzes de troca) e Mínimo (quatro números). A escolha fica salva.

## Diagnóstico da central e USB
Em Ajustes, **Ver diagnóstico da central** mostra de uma vez o Android, a memória, o Wi-Fi, o GPS, o Bluetooth LE, o USB, a Play Store, o Maps, o Waze e apps de espelhamento instalados, e o que isso permite. **Testar GPS** pede posição ao GPS da central e mostra satélites vistos, precisão e tempo até a primeira posição (sem mostrar coordenadas). **Ver USB** lista o que a porta enxerga com o celular no cabo. **Ver registro da conexão** mostra cada etapa da conexão com o adaptador, para diagnosticar falhas. Nada disso sai do aparelho.

## Maps e espelhamento com iPhone
A central não tem CarPlay e o celular é iPhone. O app não tem espelhamento próprio. O caminho recomendado é instalar na central um app de navegação offline, como o Organic Maps (precisa de GPS na central), e usar o CeratoDash ao lado dele. Veja `docs/espelhamento.md` para esse caminho e para as alternativas (Maps ou Waze na central, receptor AirPlay, adaptador de CarPlay). A tela Mapas tem atalhos para Organic Maps, OsmAnd, Google Maps e Waze.

## Limitações conhecidas
- **Só a conexão clássica foi testada no carro.** Reconexão, BLE, voz, faixa sobre o mapa, viagens, condução, USB, espelhamento e uso de uma hora ainda são incógnitas.
- Só sensores OBD-II padrão. O app pergunta ao carro quais ele responde e mostra apenas esses. Sem resposta, "--".
- O consumo é sempre uma estimativa (veja acima) e precisa de ajuste com o abastecimento real. Em descidas com o pé fora do acelerador, a estimativa fica alta (o corte de injeção não é percebido).
- A distância das viagens vem da velocidade do OBD (sem GPS), então tem pequena imprecisão.
- A descrição dos códigos de falha existe só para cerca de 85 códigos genéricos P0xxx (SAE J2012, tradução própria). Códigos do fabricante aparecem sem descrição.
- Os limites do treinador de condução são valores gerais de direção econômica, não uma especificação da Kia, e precisam de calibração. Sem GPS, o limite de velocidade é o que você configura.
- BLE: a busca e a conexão nunca foram testadas num adaptador real. Se falhar, a mensagem traz o código do erro ou a lista de serviços do adaptador; me envie.
- O app usa só km/h, °C e km/L, de propósito.
- O Google Maps funciona offline se você baixar as áreas antes. O Waze precisa de internet. O app não embute mapa (veja `docs/avaliacao-mapa-offline.md`).
- O vermelho de perigo tem contraste de 5,2:1, abaixo da meta de 7:1 (`docs/design-system.md`).

## Estrutura do projeto
- `app/src/main/java/br/com/ceratodash/obd`: conexão, protocolo ELM327, sensores (PIDs), gerenciador.
- `.../data`: preferências, viagens (SQLite), alertas, condução, voz, tabela de códigos.
- `.../service`: serviço em primeiro plano, voz, faixa sobre o mapa, início com o sistema.
- `.../ui`: telas e componentes (Views e Canvas, sem Compose).
- `app/src/test`: testes unitários com ELM327 simulado.
- `docs/`: PRD, design system, roteiro único de testes, espelhamento, assinatura, avaliação do mapa offline, licenças.

## Créditos e licenças
Fontes Rajdhani e Inter (licença OFL, em `docs/licencas/`) e a foto padrão (CC BY-SA 2.0, `docs/licencas/foto-do-carro.md`). Sem telemetria, sem análise de uso e sem envio de dados para fora do aparelho.
