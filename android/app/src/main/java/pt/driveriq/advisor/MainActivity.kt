package pt.driveriq.advisor

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.concurrent.Executors

/** Home page: on/off, the money of the day, the advice of the day on the map, and the history. */
class MainActivity : Activity() {
    private val bg = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var scroll: ScrollView
    private lateinit var navHost: LinearLayout
    private var tab = NavBar.HOME
    private var plan: DayPlan.Plan? = null
    private var outlines: List<Outline> = emptyList()
    private var week: List<WeekDay> = emptyList()

    /** The numbers of the day move while driving: redraw every minute while the page is open. */
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 60_000)
        }
    }

    private val actions by lazy {
        HomeActions(
            toggle = { on ->
                prefs.enabled = on
                if (!on) OfferReaderService.instance?.hideCard()
                refresh()
            },
            dayButton = { if (Workday.isRunning(this)) endDay() else startDay() },
            pauseButton = {
                if (Workday.isPaused(this)) Workday.resume(this) else Workday.pause(this)
                refresh()
            },
            fixProblems = {
                if (OfferReaderService.instance == null) startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                else startActivity(Intent(this, SettingsActivity::class.java))
            },
            openTab = { goTo(it) },
            setValue = { key, v ->
                val plan = ExpensePlan.load(this)
                when (key) {
                    "dayGoal" -> prefs.dailyGoalCents = Math.round(v * 100).toInt()
                    "monthGoal" -> prefs.monthGoalCents = Math.round(v * 100).toInt()
                    "insurance" -> ExpensePlan.save(this, plan.copy(insuranceCents = Math.round(v * 100).toInt()))
                    "irs" -> ExpensePlan.save(this, plan.copy(irsPct = v.coerceIn(0.0, 60.0)))
                    "social" -> ExpensePlan.save(this, plan.copy(socialSecurity = v > 0))
                }
                refresh()
            },
            setChargingToday = { cents ->
                ChargingDay.set(this, java.time.LocalDate.now(Zones.LISBON), cents)
                refresh()
            },
            startPersonal = { startPersonal() },
            stopPersonal = { km, note ->
                Personal.stop(this, km, note)
                if (Workday.current(this) == null) WorkdayService.stopGps(this)
                refresh()
            },
            addPersonal = { date, km, note ->
                Personal.add(this, date, km, note)
                refresh()
            },
            deletePersonal = { startedAt ->
                Personal.delete(this, startedAt)
                refresh()
            },
            setPersonalCharging = { month, cents ->
                PersonalCharging.set(this, month, cents)
                refresh()
            },
            addReading = { km ->
                Odometer.add(this, java.time.LocalDate.now(Zones.LISBON), km)
                refresh()
            },
            setKm = { month, km ->
                KmActuals.set(this, month, km)
                refresh()
            },
            setWeekly = { week, uber, bolt ->
                WeeklyActuals.set(this, week, uber, bolt)
                refresh()
            },
            setTolls = { month, cents ->
                TollActuals.set(this, month, cents)
                refresh()
            },
            setCharging = { month, cents ->
                ChargingActuals.set(this, month, cents)
                refresh()
            },
            setOutcome = { id, outcome ->
                bg.execute {
                    DecisionLog.setOutcome(this, id, outcome, byHand = true)
                    runOnUiThread { refresh() }
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F17")) }
        navHost = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F131A"))
            fitsSystemWindows = true
        }
        setContentView(navHost)
        tab = savedInstanceState?.getInt("tab") ?: intent.getIntExtra("tab", NavBar.HOME)
        drawNav()
        DayPlan.schedule(this)
        bg.execute {
            plan = DayPlan.today(this)
            outlines = Engine.model(this)?.outlines.orEmpty()
            week = Engine.model(this)?.week.orEmpty()
            runOnUiThread { refresh() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    /** Back from Definições: the bar sends us here with the tab to show. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        goTo(intent.getIntExtra("tab", NavBar.HOME))
    }

    private fun goTo(t: Int) {
        if (t == NavBar.SETTINGS) {
            startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            return
        }
        tab = t
        drawNav()
        scroll.scrollTo(0, 0)
        refresh()
    }

    /** The page on top, the bar below it. */
    private fun drawNav() {
        navHost.removeAllViews()
        navHost.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        navHost.addView(NavBar(this, tab) { goTo(it) }.build())
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun problems(): List<String> = buildList {
        if (OfferReaderService.instance == null) add("Leitura das propostas desligada")
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) add("Sem localização: os km do dia não contam")
        if (Engine.loadError != null) add("Sem histórico carregado")
    }

    private fun refresh() {
        val state = HomeState(
            enabled = prefs.enabled,
            problems = problems(),
            today = Workday.current(this),
            running = Workday.isRunning(this),
            paused = Workday.isPaused(this),
            goalCents = prefs.goalCents(),
            plan = plan,
            outlines = outlines,
            week = week,
            history = Workday.history(this),
            decisions = DecisionLog.load(this),
            jobCents = prefs.jobCents,
            car = CarStore.load(this),
            actualCharging = ChargingActuals.load(this),
            extraTolls = TollActuals.load(this),
            weeklyActuals = WeeklyActuals.load(this),
            // The work km: the odometer ones minus the personal trips'; the month's total put in by hand wins over them.
            monthKm = Personal.workKms(Odometer.monthKms(Odometer.load(this)), Personal.monthKm(Personal.load(this))) + KmActuals.load(this),
            personalRunning = Personal.running(this),
            personalSince = Personal.startedAt(this),
            personalKm = Personal.currentKm(this),
            personalTrips = Personal.load(this),
            personalCharging = PersonalCharging.load(this),
            carCosts = Workday.car(this),
            odometerDue = Odometer.due(Odometer.load(this), java.time.LocalDate.now(Zones.LISBON)),
            carKm = CarStore.load(this).odometerKm,
            dayGoalCents = prefs.dailyGoalCents,
            monthGoalCents = prefs.monthGoalCents,
            expenses = ExpensePlan.load(this),
        )
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(HomeView(this, actions).build(state, tab), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun startDay() {
        bg.execute { DayPlan.notify(this) }
        val need = listOf(Manifest.permission.ACCESS_FINE_LOCATION) + if (android.os.Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList()
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 2) else WorkdayService.start(this)
        refresh()
    }

    /** Ends the day; the odometer km, if given, replace the GPS km. */
    /** Starts a personal trip: the GPS must be allowed; the permission is asked first when it is not. */
    private fun startPersonal() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 3)
            return
        }
        Personal.start(this)
        WorkdayService.startGps(this)
        refresh()
    }

    private fun endDay() {
        val km = EditText(this).apply {
            hint = "Km pelo conta-km (opcional)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        AlertDialog.Builder(this)
            .setTitle("Terminar o dia?")
            .setMessage("Os km do GPS ficam, a não ser que escrevas os do conta-km.")
            .setView(km)
            .setPositiveButton("Terminar") { _, _ ->
                WorkdayService.stop(this, km.text.toString().replace(',', '.').toDoubleOrNull())
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startPersonal()
            return
        }
        if (requestCode == 2 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            WorkdayService.start(this)
            refresh()
        }
    }
}
