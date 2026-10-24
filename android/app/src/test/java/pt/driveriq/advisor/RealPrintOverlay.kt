package pt.driveriq.advisor

import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The card drawn on top of a real screenshot of the Bolt app (personal data: the picture lives in
 * ../data/prints, outside the repository), where the app would put it: below Decline and above the
 * offer sheet. Runs only when DRIVERIQ_MODEL points to the model and the picture is there.
 */
class RealPrintOverlay {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    // The English Bolt screen: Thursday 29/10, 08:00, a medium day, the 4th trip.
    private val texts = listOf(
        "Decline", "Bolt", "Toll Fee • €3.20", "1.09x High demand", "€49.32 (NET, tax included)", "Gianfranco", "2 min • 0.5 km",
        "Chão do Loureiro, Castelo São Jorge", "1 stop", "87 min • 83.2 km", "Hotel Florescente, Rua das Portas de Santo Antão 99, Lisbon", "Accept",
    )
    private val now: ZonedDateTime = ZonedDateTime.of(LocalDate.parse("2026-10-29"), LocalTime.of(8, 0), ZoneId.of("Europe/Lisbon"))

    private fun model(): AdvisorModel? = System.getenv("DRIVERIQ_MODEL")?.let { File(it) }?.takeIf { it.exists() }?.let { AdvisorModel.parse(it.readText()) }
    private fun picture(): File? = System.getenv("DRIVERIQ_MODEL")?.let { File(File(it).parentFile, "prints/bolt-83km-quinta-8h.png") }?.takeIf { it.exists() }

    private fun view(m: AdvisorModel): AdviceView {
        val offer = OfferParser.parse("bolt", texts)!!
        val zones = Zones(m.zones)
        fun locate(a: String?): Engine.Located? {
            KnownPlaces.find(a)?.let { spot -> zones.fromAddress(a)?.let { zone -> return Engine.Located(zone, spot.lat, spot.lng, null) } }
            val known = m.places.fromAddress(a)
            val zone = zones.fromAddress(a)
            if (known != null && zone != null) return Engine.Located(zone, known.lat, known.lng, known.freguesia)
            if (zone != null) Streets.place(m.streets, m.streetsByNumber, a, zone.label)?.let { return Engine.Located(zone, it.lat, it.lng, it.freguesia) }
            return zone?.let { Engine.Located(it) }
        }
        val dest = locate(offer.destinationAddress)
        val here = locate(offer.pickupAddress) ?: zones.fromAddress("x, 1100-001 Lisboa")?.let { Engine.Located(it) }
        fun sit(l: Engine.Located?) = Zones.situation(l?.zone ?: Zone("?", "?", "?"), now).copy(lat = l?.lat, lng = l?.lng, freguesia = l?.freguesia)
        val day = DayView(DayLevel.NORMAL, "Dia normal", "movimento médio · 4.ª viagem", 1.0)
        val opts = SimOptions(costPerKmCents = m.defaultCostPerKmCents, emptyKmPerTrip = m.emptyKmPerTrip, waitFactor = 1.0, runs = 1000)
        val pickupMin = offer.pickupMin ?: Engine.estimatePickupMin(offer.pickupKm)
        val tripMin = offer.tripMin ?: 8.0
        val advice = Advisor.adviseOffer(m.after, Offer(offer.earningsCents, pickupMin, tripMin, sit(dest), offer.pickupKm, offer.tripKm, offer.tollCents), sit(here), opts)
        val base = AdviceView(offer, advice, dest, here, m.defaultCostPerKmCents, pickupMin + tripMin, now.toLocalTime().plusMinutes(Math.round(pickupMin + tripMin)), day, big = offer.earningsCents >= 3000)
        val verdict = Rules.apply(base, DriverRules(43, 1280, null, null, 0), now.hour * 60 + now.minute, null, offer.surge)
        return base.copy(verdict = verdict)
    }

    /** The screenshot as the whole screen and the card where ScreenProbe puts it (Decline ends at 10.5%, the sheet starts at 46.4%). */
    private fun overlay(v: AdviceView, level: String): View {
        val ctx = paparazzi.context
        val d = ctx.resources.displayMetrics.density
        val screenH = (891 * d).toInt()
        val band = ScreenProbe.band("bolt", (screenH * 0.105).toInt(), (screenH * 0.464).toInt(), screenH, (24 * d).toInt(), d)
        val card = AdviceCard(ctx, 0)
        val content = when (level) {
            "bola" -> card.buildDot(v) {}
            "compacto" -> card.buildCompact(v) {}
            else -> card.build(v, false) {}
        }
        val box = if (level == "bola") content else MaxHeightScrollView(ctx, maxOf(band.heightPx, (120 * d).toInt())).apply { addView(content) }
        return FrameLayout(ctx).apply {
            addView(ImageView(ctx).apply { setImageBitmap(BitmapFactory.decodeFile(picture()!!.path)); scaleType = ImageView.ScaleType.FIT_XY }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(box, FrameLayout.LayoutParams(if (level == "bola") ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, if (level == "bola") Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.TOP).apply {
                setMargins((12 * d).toInt(), band.topPx, (12 * d).toInt(), 0)
            })
        }
    }

    @Test
    fun compacto() {
        val m = model(); assumeTrue(m != null && picture() != null)
        val v = view(m!!)
        File("build/proposta-bolt83.txt").writeText("light=${v.verdict?.light} advisor=${v.advice.light} gain=${v.verdict?.gainCents} accept=${v.advice.accept.net50} decline=${v.advice.decline.net50} ev=${v.advice.accept.evidence} notes=${v.verdict?.notes?.map { it.text }} surge=${v.offer.surge} toll=${v.offer.tollCents} big=${v.big}")
        paparazzi.snapshot(overlay(v, "compacto"))
    }

    @Test
    fun resumido() {
        val m = model(); assumeTrue(m != null && picture() != null)
        paparazzi.snapshot(overlay(view(m!!), "resumido"))
    }

    @Test
    fun bola() {
        val m = model(); assumeTrue(m != null && picture() != null)
        paparazzi.snapshot(overlay(view(m!!), "bola"))
    }
}
