package br.com.ceratodash.ui

import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import br.com.ceratodash.data.DashLayout
import br.com.ceratodash.data.Prefs

/** Escolha do layout do painel. O layout escolhido fica salvo e vale para o painel principal. */
class LayoutsScreen(
    private val activity: AppCompatActivity,
    private val onChosen: (DashLayout) -> Unit
) : ScrollView(activity) {

    private val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    init {
        setPadding(activity.dp(24), activity.dp(16), activity.dp(24), activity.dp(16))
        clipToPadding = false
        addView(box)
        refresh()
    }

    fun refresh() {
        box.removeAllViews()
        box.addView(activity.label("Layouts", 24f, Theme.TEXT, true))
        box.addView(
            activity.label("Escolha como o painel é mostrado. A escolha fica salva.", Theme.LABEL, Theme.MUTED),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(4) }
        )
        val current = Prefs.layout(activity)
        for (l in DashLayout.values()) {
            val on = l == current
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = if (on) activity.rounded(Theme.HIGH, 16, Theme.INFO, 2) else activity.rounded(Theme.SURFACE)
                setPadding(activity.dp(16), activity.dp(12), activity.dp(16), activity.dp(12))
            }
            card.addView(activity.label(l.label + if (on) "   (em uso)" else "", 20f, if (on) Theme.INFO else Theme.TEXT, true))
            card.addView(activity.label(l.desc, Theme.TEXT_SIZE, Theme.MUTED))
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(activity.bigButton(if (on) "Usando" else "Usar este layout") {
                Prefs.setLayout(activity, l)
                onChosen(l)
                refresh()
            }.also {
                it.stateStyle(activity, on)
                it.enable(!on)
            })
            card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(8) })
            box.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(12) })
        }
    }
}