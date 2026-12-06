package br.com.ceratodash.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import br.com.ceratodash.R
import br.com.ceratodash.data.AlertLimits
import br.com.ceratodash.data.AppState
import br.com.ceratodash.data.Alerts
import br.com.ceratodash.data.LiveCoach
import br.com.ceratodash.data.LiveEco
import br.com.ceratodash.data.Prefs
import br.com.ceratodash.data.TripLive
import br.com.ceratodash.obd.ConnState
import br.com.ceratodash.obd.ObdManager
import br.com.ceratodash.obd.ObdStatus
import br.com.ceratodash.obd.Transport
import br.com.ceratodash.service.ObdService
import br.com.ceratodash.service.Speaker
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private companion object {
        const val PAINEL = 0
        const val LAYOUTS = 1
        const val TELEMETRIA = 2
        const val CONDUCAO = 3
        const val DIAGNOSTICO = 4
        const val VIAGENS = 5
        const val MAPAS = 6
        const val AJUSTES = 7
        const val FADE_MS = 150L
    }

    private class NavItem(val name: String, val icon: Int)

    private val nav = listOf(
        NavItem("Painel", R.drawable.ic_nav_painel),
        NavItem("Layouts", R.drawable.ic_nav_layouts),
        NavItem("Telemetria", R.drawable.ic_nav_telemetria),
        NavItem("Condução", R.drawable.ic_nav_conducao),
        NavItem("Diagnóstico", R.drawable.ic_nav_diagnostico),
        NavItem("Viagens", R.drawable.ic_nav_viagens),
        NavItem("Mapas", R.drawable.ic_nav_mapas),
        NavItem("Ajustes", R.drawable.ic_nav_ajustes)
    )

    private lateinit var dash: DashboardView
    private lateinit var telemetry: TelemetryScreen
    private lateinit var layoutsScreen: LayoutsScreen
    private lateinit var coachScreen: CoachScreen
    private lateinit var trips: TripsScreen
    private lateinit var settings: SettingsScreen
    private lateinit var hotspotPanel: HotspotPanel
    private lateinit var banner: AlertBanner
    private lateinit var coachBanner: CoachBanner
    private lateinit var status: StatusIndicator
    private val screens = ArrayList<View>()
    private val railItems = ArrayList<TextView>()
    private var current = PAINEL
    private var limits = AlertLimits()

    private val match = LinearLayout.LayoutParams.MATCH_PARENT
    private val wrap = LinearLayout.LayoutParams.WRAP_CONTENT

    private lateinit var search: AdapterSearch

    /** O que fazer quando a permissão de localização for concedida (busca BLE ou teste de GPS). */
    private var pendingLocationAction: (() -> Unit)? = null

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingLocationAction
        pendingLocationAction = null
        if (granted) {
            action?.invoke()
        } else {
            toast("Sem a permissão de localização esta função não funciona. Para achar o adaptador, use Digitar endereço.")
        }
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            if (CarPhoto.save(this, uri)) {
                dash.reloadPhoto()
                settings.refresh()
                toast("Foto atualizada.")
            } else {
                toast("Não consegui ler essa imagem. Use um arquivo PNG ou JPG.")
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.activityVisible = true
    }

    override fun onStop() {
        AppState.activityVisible = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ObdManager.fuel = Prefs.fuel(this)
        limits = Prefs.limits(this)
        LiveCoach.applySettings(Prefs.coachStyle(this), Prefs.speedMax(this), Prefs.badL100(this))
        ObdManager.consCal = Prefs.consCal(this)
        LiveEco.load(this)
        setContentView(buildUi())
        dash.limits = limits
        dash.eco = LiveEco.settings(this)
        dash.layout = Prefs.layout(this)
        dash.facingLeft = Prefs.carFacingLeft(this)
        show(PAINEL, animate = false)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ObdManager.telemetry.collect {
                        dash.update(it)
                        banner.show(Alerts.evaluate(it, limits))
                        hotspotPanel.update(it, limits)
                        if (current == TELEMETRIA) telemetry.refresh()
                    }
                }
                launch { ObdManager.status.collect { status.render(it) } }
                launch {
                    TripLive.current.collect {
                        trips.setLive(it)
                        dash.trip = it
                        telemetry.setTrip(it)
                    }
                }
                // A faixa verde do conta-giros muda quando o aprendizado avança.
                launch { LiveEco.km.collect { dash.eco = LiveEco.settings(this@MainActivity) } }
                launch { TripLive.version.collect { trips.reload() } }
                launch {
                    LiveCoach.snapshot.collect {
                        coachBanner.show(it.tip)
                        if (current == CONDUCAO) coachScreen.render(it)
                    }
                }
            }
        }
        // O serviço é o dono da conexão. Se ele ainda não está rodando, inicia.
        if (!ObdManager.isRunning) {
            if (Prefs.adapter(this) == null) {
                ObdManager.status.value =
                    ObdStatus(ConnState.DESCONECTADO, "abra Ajustes e escolha o adaptador")
            } else {
                ObdService.start(this)
            }
        }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Theme.BG)
        }

        // Navegação lateral: ícone grande com rótulo, alvo mínimo de 64 dp. Rola se a tela for baixa.
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.SURFACE)
        }
        for ((i, n) in nav.withIndex()) {
            val item = TextView(this).apply {
                text = n.name
                textSize = Theme.MIN_SIZE
                typeface = Theme.bodyMedium
                gravity = Gravity.CENTER
                minHeight = dp(64)
                compoundDrawablePadding = dp(2)
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener { show(i) }
            }
            railItems.add(item)
            rail.addView(item, LinearLayout.LayoutParams(dp(104), dp(72)))
        }
        val railScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(Theme.SURFACE)
            addView(rail)
        }
        root.addView(railScroll, LinearLayout.LayoutParams(wrap, match))

        // Conteúdo: status, alerta e dica em cima; a tela escolhida embaixo.
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        status = StatusIndicator(this).apply { setPadding(dp(24), dp(10), dp(24), dp(10)) }
        content.addView(status, LinearLayout.LayoutParams(match, wrap))
        banner = AlertBanner(this)
        content.addView(banner, LinearLayout.LayoutParams(match, wrap))
        coachBanner = CoachBanner(this)
        content.addView(coachBanner, LinearLayout.LayoutParams(match, wrap))

        val frame = FrameLayout(this)
        dash = DashboardView(this)
        telemetry = TelemetryScreen(this)
        coachScreen = CoachScreen(this)
        trips = TripsScreen(this)
        hotspotPanel = HotspotPanel(this)
        search = AdapterSearch(this) { address, name, transport -> adapterChosen(address, name, transport) }
        dash.onHotspot = { hotspotPanel.show(it, ObdManager.telemetry.value, limits) }
        settings = SettingsScreen(
            this,
            { pickAdapter() },
            { l ->
                limits = l
                dash.limits = l
            },
            { launchPhotoPicker() },
            { applyPrefs() },
            { testVoice() },
            { toggleOverlay() },
            { searchAdapter() },
            { search.openManual() },
            { LogDialog.show(this) },
            { UsbDialog.show(this) },
            { DeviceDialog.show(this) },
            { testGps() }
        )
        layoutsScreen = LayoutsScreen(this) { applyLayout(it) }
        screens.add(dash)
        screens.add(layoutsScreen)
        screens.add(telemetry)
        screens.add(coachScreen)
        screens.add(DiagnosticScreen(this))
        screens.add(trips)
        screens.add(MapsScreen(this) { pkgs, nome -> openApp(pkgs, nome) })
        screens.add(settings)
        for (s in screens) frame.addView(s, FrameLayout.LayoutParams(match, match))
        frame.addView(
            hotspotPanel,
            FrameLayout.LayoutParams(dp(380), wrap, Gravity.CENTER)
        )
        content.addView(frame, LinearLayout.LayoutParams(match, 0, 1f))
        root.addView(content, LinearLayout.LayoutParams(0, match, 1f))
        return root
    }

    /** Reaplica estilo de condução, limite de velocidade, posição dos pontos e foto. */
    private fun applyPrefs() {
        LiveCoach.applySettings(Prefs.coachStyle(this), Prefs.speedMax(this), Prefs.badL100(this))
        ObdManager.consCal = Prefs.consCal(this)
        dash.eco = LiveEco.settings(this)
        dash.layout = Prefs.layout(this)
        dash.facingLeft = Prefs.carFacingLeft(this)
        dash.reloadPhoto()
        coachScreen.rebuild()
    }

    /** Fala uma frase de teste. Se a central não tiver voz em português, mostra o motivo. */
    private fun testVoice() {
        Speaker.init(this)
        val problema = Speaker.problem
        if (problema != null) {
            toast(problema)
            return
        }
        Speaker.speak("Voz do CeratoDash funcionando.")
        if (!Speaker.ready) toast("Preparando a voz. Se não falar, toque em Testar voz de novo.")
    }

    /** Escolheu um adaptador (da busca BLE ou do endereço digitado): guarda e conecta. */
    private fun adapterChosen(address: String, name: String?, transport: Transport) {
        Prefs.setAdapter(this, address)
        Prefs.setAdapterName(this, name)
        Prefs.setTransport(this, transport)
        ObdService.start(this)
        settings.refresh()
        toast("Adaptador escolhido. Conectando por ${transport.label}...")
    }

    /** Confere Bluetooth LE, Bluetooth ligado e permissão de localização, e abre a busca. */
    private fun searchAdapter() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            toast("Esta central não tem Bluetooth LE, então não consegue falar com adaptadores só BLE.")
            return
        }
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            toast("Ligue o Bluetooth da central.")
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            pendingLocationAction = { startSearch() }
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }
        startSearch()
    }

    /** Teste de GPS: pede a permissão de localização se ainda não houver e abre o teste. */
    private fun testGps() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            pendingLocationAction = { GpsDialog.show(this) }
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            return
        }
        GpsDialog.show(this)
    }

    private fun startSearch() {
        // Libera o adaptador: um adaptador BLE conectado ao app não aparece na busca.
        ObdService.stop(this)
        search.open()
    }

    /** Liga ou desliga a faixa sobre o mapa. Sem a permissão de sobreposição, tenta abrir a tela dela; se a central não tiver, avisa e não força. */
    private fun toggleOverlay() {
        if (Prefs.overlay(this)) {
            Prefs.setOverlay(this, false)
            AppState.overlayProblem = null
            settings.refresh()
            return
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                toast("Permita Sobrepor outros apps para o CeratoDash e volte para ligar a faixa.")
            } catch (e: Exception) {
                toast("Esta central não permite sobreposição. O app só abre o mapa e continua lendo em segundo plano.")
            }
            return
        }
        Prefs.setOverlay(this, true)
        AppState.overlayProblem = null
        settings.refresh()
    }

    /** Aplica o layout escolhido e volta ao painel para você ver. */
    private fun applyLayout(l: br.com.ceratodash.data.DashLayout) {
        dash.layout = l
        show(PAINEL)
        toast("Layout ${l.label}.")
    }

    private fun launchPhotoPicker() {
        try {
            pickPhoto.launch("image/*")
        } catch (e: ActivityNotFoundException) {
            toast("Esta central não tem seletor de arquivos. Troque o arquivo car_photo.jpg do projeto e gere o APK de novo.")
        }
    }

    private fun show(index: Int, animate: Boolean = true) {
        val changed = index != current
        current = index
        if (index != PAINEL) hotspotPanel.hide()
        for ((i, s) in screens.withIndex()) {
            if (i == index) {
                s.visibility = View.VISIBLE
                if (animate && changed) {
                    // Transição curta (150 ms), a única animação fora dos ponteiros.
                    s.alpha = 0f
                    s.animate().alpha(1f).setDuration(FADE_MS).start()
                } else {
                    s.alpha = 1f
                }
            } else {
                s.animate().cancel()
                s.visibility = View.GONE
            }
        }
        for ((i, item) in railItems.withIndex()) {
            val on = i == index
            val color = if (on) Theme.INFO else Theme.MUTED
            item.setTextColor(color)
            item.setBackgroundColor(if (on) Theme.HIGH else Theme.SURFACE)
            val icon = ContextCompat.getDrawable(this, nav[i].icon)?.mutate()
            icon?.setTint(color)
            item.setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null)
        }
        if (index == LAYOUTS) layoutsScreen.refresh()
        if (index == TELEMETRIA) telemetry.refresh()
        if (index == CONDUCAO) coachScreen.render(LiveCoach.snapshot.value)
        if (index == VIAGENS) trips.reload()
        if (index == AJUSTES) settings.refresh()
    }

    @SuppressLint("MissingPermission")
    private fun bonded(): List<BluetoothDevice>? {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) {
            toast("Esta central não tem Bluetooth.")
            return null
        }
        if (!adapter.isEnabled) {
            toast("Ligue o Bluetooth da central.")
            return null
        }
        return try {
            adapter.bondedDevices.toList()
        } catch (e: SecurityException) {
            toast("Sem permissão de Bluetooth.")
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun pickAdapter() {
        val devices = bonded() ?: return
        if (devices.isEmpty()) {
            toast("Nenhum aparelho pareado. Pareie o adaptador OBDII nos ajustes de Bluetooth da central.")
            return
        }
        val names = devices.map { "${it.name ?: "Sem nome"}\n${it.address}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Escolha o adaptador OBDII")
            .setItems(names) { _, i ->
                Prefs.setAdapter(this, devices[i].address)
                Prefs.setAdapterName(this, devices[i].name)
                Prefs.setTransport(this, Transport.AUTO)
                ObdService.start(this)
                settings.refresh()
            }
            .show()
    }

    /** Abre o primeiro pacote instalado da lista (um app pode ter versões com nomes de pacote diferentes). */
    private fun openApp(pkgs: List<String>, nome: String) {
        val intent = pkgs.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (intent == null) toast("$nome não está instalado nesta central.") else startActivity(intent)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
