package pt.driveriq.advisor

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Rule
import org.junit.Test

/** The settings screen drawn without a phone: closed (as it opens) and with every group open. */
class SettingsSnapshotTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, renderingMode = SessionParams.RenderingMode.V_SCROLL)

    private fun screen(open: Boolean, only: String? = null): View {
        val activity = SettingsActivity()
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java).apply { isAccessible = true }.invoke(activity, paparazzi.context)
        // An Activity would set its task description while taking its theme; with the theme already there it does not.
        android.view.ContextThemeWrapper::class.java.getDeclaredField("mTheme").apply { isAccessible = true }.set(activity, paparazzi.context.theme)
        activity.startOpen = open
        activity.openOnly = only
        val content = activity.buildContent()
        return FrameLayout(paparazzi.context).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(content)
        }
    }

    /** A slice of one group (its body children from..to), alone on the page, so it is drawn big enough to read. */
    private fun slice(card: Int, from: Int, to: Int, title: String): View {
        val view = screen(false, title)
        val root = (view as FrameLayout).getChildAt(0) as android.widget.LinearLayout
        for (i in 0 until root.childCount) if (i != card) root.getChildAt(i).visibility = View.GONE
        val body = (root.getChildAt(card) as android.widget.LinearLayout).getChildAt(1) as android.widget.LinearLayout
        for (i in 1 until body.childCount) if (i < from || i >= to) body.getChildAt(i).visibility = View.GONE
        return view
    }

    private fun sample() = AdviceView(
        offer = ParsedOffer("uber", 1250, 5.0, 1.5, 20.0, 8.0, null, "Rua A 1, Sintra"),
        advice = Advice("verde", Forecast(0, 0, 0, 0, 0.0, 1600, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20)), Forecast(0, 0, 0, 0, 0.0, 1000, 0.4, 0.7, 0.1, 10.0, emptyList(), null, Evidence("rua", 20)), false),
        destination = null, current = null, costPerKmCents = 15.0, offerMin = 25.0, arrival = java.time.LocalTime.of(10, 0),
    )

    /** The test simulation of the tools group at a card level: the four buttons and the card. */
    private fun preview(step: Int): View {
        val activity = SettingsActivity()
        ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java).apply { isAccessible = true }.invoke(activity, paparazzi.context)
        android.view.ContextThemeWrapper::class.java.getDeclaredField("mTheme").apply { isAccessible = true }.set(activity, paparazzi.context.theme)
        activity.openOnly = "Ferramentas"
        val root = activity.buildContent()
        activity.showPreview(sample(), step)
        for (i in 0 until root.childCount) if (i != 12) root.getChildAt(i).visibility = View.GONE
        val body = (root.getChildAt(12) as android.widget.LinearLayout).getChildAt(1) as android.widget.LinearLayout
        val keep = body.childCount - 3 // the preview box is third from the end
        for (i in 0 until body.childCount) if (i != keep) body.getChildAt(i).visibility = View.GONE
        return FrameLayout(paparazzi.context).apply {
            setBackgroundColor(Color.parseColor("#0B0F17"))
            addView(root)
        }
    }

    @Test fun previewDot() = paparazzi.snapshot(preview(0))
    @Test fun previewMedium() = paparazzi.snapshot(preview(1))

    @Test fun closed() = paparazzi.snapshot(screen(false))

    @Test fun open() = paparazzi.snapshot(screen(true))

    // One group at a time: the snapshot is scaled to a fixed height, so a short page is read better.
    @Test fun groupCard() = paparazzi.snapshot(screen(false, "Cartão e sons"))
    @Test fun groupDay() = paparazzi.snapshot(screen(false, "Dia e avisos"))
    @Test fun groupPermissions() = paparazzi.snapshot(screen(false, "Permissões e leitura"))
    @Test fun rules1() = paparazzi.snapshot(slice(5, 0, 15, "As tuas regras"))
    @Test fun rules2() = paparazzi.snapshot(slice(5, 15, 25, "As tuas regras"))
    @Test fun rules3() = paparazzi.snapshot(slice(5, 25, 60, "As tuas regras"))
    @Test fun car1() = paparazzi.snapshot(slice(6, 0, 14, "Carro, custos e portagens"))
    @Test fun car2() = paparazzi.snapshot(slice(6, 14, 60, "Carro, custos e portagens"))
    @Test fun expenses1() = paparazzi.snapshot(slice(7, 0, 13, "Despesas e impostos"))
    @Test fun expenses2() = paparazzi.snapshot(slice(7, 13, 27, "Despesas e impostos"))
    @Test fun expenses3() = paparazzi.snapshot(slice(7, 27, 80, "Despesas e impostos"))
    @Test fun balance() = paparazzi.snapshot(slice(8, 0, 60, "Balanço: trabalho e carro"))
    @Test fun position1() = paparazzi.snapshot(slice(4, 0, 12, "Posição do cartão"))
    @Test fun position2() = paparazzi.snapshot(slice(4, 12, 60, "Posição do cartão"))
    @Test fun tools1() = paparazzi.snapshot(slice(12, 0, 8, "Ferramentas"))
    @Test fun tools2() = paparazzi.snapshot(slice(12, 8, 60, "Ferramentas"))
}
