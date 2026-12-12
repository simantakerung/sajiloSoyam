package com.soyam.sajilo

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import kotlin.concurrent.thread

class Home : Activity() {
    private val REQ_WALL = 11
    private lateinit var root: FrameLayout
    private lateinit var drawer: LinearLayout
    private lateinit var grid: GridView
    private lateinit var search: EditText
    private var apps = listOf<ResolveInfo>()
    private var shown = listOf<ResolveInfo>()
    private var torchOn = false
    private val prefs by lazy { getSharedPreferences("sajilo", MODE_PRIVATE) }
    private var iconDp: Int
        get() = prefs.getInt("iconDp", 54)
        set(v) { prefs.edit().putInt("iconDp", v).apply() }
    private var downY = 0f
    private val dp get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        root = FrameLayout(this)
        setContentView(root)
        loadApps()
        buildHome()
        buildDrawer()
        if (intent?.action == Intent.ACTION_SET_WALLPAPER) pickWallpaper()
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        setIntent(i)
        if (i?.action == Intent.ACTION_SET_WALLPAPER) pickWallpaper()
        else if (i?.hasCategory(Intent.CATEGORY_HOME) == true) closeDrawer()
    }

    override fun onBackPressed() { if (drawer.translationY < drawer.height) closeDrawer() }

    // ---------- data ----------
    private fun loadApps() {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(q, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        shown = apps
    }

    // ---------- home screen ----------
    private fun buildHome() {
        val scrim = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x66000000, 0x00000000, 0x88000000.toInt()))
        }
        root.addView(scrim, -1, -1)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(24), px(64), px(24), px(24))
            isLongClickable = true
            setOnLongClickListener { showMenu(); true }
        }
        val clock = TextClock(this).apply {
            format12Hour = "h:mm"; format24Hour = "HH:mm"
            textSize = 64f; setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setShadowLayer(8f, 0f, 2f, 0x66000000)
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"; format24Hour = "EEEE, d MMMM"
            textSize = 16f; setTextColor(0xE6FFFFFF.toInt()); setShadowLayer(6f, 0f, 1f, 0x66000000)
        }
        val bar = TextView(this).apply {
            text = "Search apps"; textSize = 15f; setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), 0, px(20), 0)
            background = glass(28, 0x33FFFFFF)
            setOnClickListener { openDrawer() }
        }
        col.addView(clock); col.addView(date)
        col.addView(bar, LinearLayout.LayoutParams(-1, px(52)).apply { topMargin = px(24) })

        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("Camera" to R.drawable.ic_camera, "Photos" to R.drawable.ic_photos,
            "Clock" to R.drawable.ic_clock, "Torch" to R.drawable.ic_torch, "Settings" to R.drawable.ic_settings)
            .forEach { (n, r) -> quick.addView(tile(n, r, true) { quickAction(n) }, LinearLayout.LayoutParams(0, -2, 1f)) }
        col.addView(quick, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(28) })
        root.addView(col, -1, -1)

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(px(8), px(14), px(8), px(14)); background = glass(32, 0x40FFFFFF); elevation = px(8).toFloat()
        }
        listOf(R.drawable.ic_phone to Intent(Intent.ACTION_DIAL),
            R.drawable.ic_contacts to Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people/")),
            R.drawable.ic_messages to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            R.drawable.ic_internet to Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
            .forEach { (r, i) -> dock.addView(tile("", r, false) { safeStart(i) }, LinearLayout.LayoutParams(0, -2, 1f)) }
        root.addView(dock, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(px(14), 0, px(14), px(28))
        })
        // swipe-up gesture on the home screen
        root.setOnTouchListener { _, e ->
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> downY = e.rawY
                android.view.MotionEvent.ACTION_UP -> if (downY - e.rawY > px(80)) openDrawer()
            }
            false
        }
        root.setOnLongClickListener { showMenu(); true }
    }

    private fun tile(label: String, res: Int, withLabel: Boolean, click: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(ImageView(context).apply { setImageResource(res); elevation = px(4).toFloat() }, px(iconDp), px(iconDp))
            if (withLabel) addView(TextView(context).apply {
                text = label; textSize = 11f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                setShadowLayer(4f, 0f, 1f, 0x99000000.toInt()); setPadding(0, px(6), 0, 0)
            })
            setPadding(0, px(6), 0, px(6))
            setOnClickListener { click() }
            setOnTouchListener { v, e -> press(v, e); false }
        }

    private fun press(v: View, e: android.view.MotionEvent) {
        when (e.action) {
            android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(.88f).scaleY(.88f).setDuration(90).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(3f)).start()
        }
    }

    private fun glass(r: Int, c: Int) = GradientDrawable().apply {
        cornerRadius = px(r).toFloat(); setColor(c); setStroke(px(1), 0x33FFFFFF)
    }

    // ---------- drawer ----------
    private fun buildDrawer() {
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(20), px(56), px(20), 0)
            setBackgroundColor(0xE6101520.toInt()); isClickable = true
        }
        search = EditText(this).apply {
            hint = "Search apps"; setHintTextColor(0x99FFFFFF.toInt()); setTextColor(Color.WHITE)
            textSize = 15f; setSingleLine(); background = glass(26, 0x26FFFFFF); setPadding(px(20), 0, px(20), 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val f = s.toString().trim().lowercase()
                    shown = apps.filter { it.loadLabel(packageManager).toString().lowercase().contains(f) }
                    (grid.adapter as BaseAdapter).notifyDataSetChanged()
                }
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            })
        }
        grid = GridView(this).apply {
            numColumns = 4; verticalSpacing = px(14); selector = null; overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, px(20), 0, px(20)); clipToPadding = false
            adapter = object : BaseAdapter() {
                override fun getCount() = shown.size
                override fun getItem(p: Int) = shown[p]
                override fun getItemId(p: Int) = p.toLong()
                override fun getView(p: Int, v: View?, g: ViewGroup?): View {
                    val ri = shown[p]
                    val l = LinearLayout(this@Home).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                        addView(ImageView(context).apply { setImageDrawable(ri.loadIcon(packageManager)) }, px(iconDp), px(iconDp))
                        addView(TextView(context).apply {
                            text = ri.loadLabel(packageManager); textSize = 11f; setTextColor(Color.WHITE)
                            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                            setPadding(px(2), px(6), px(2), 0)
                        })
                        setOnTouchListener { vv, e -> press(vv, e); false }
                    }
                    return l
                }
            }
            setOnItemClickListener { _, _, p, _ ->
                val a = shown[p].activityInfo
                safeStart(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(a.packageName, a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                closeDrawer()
            }
        }
        drawer.addView(search, -1, px(50))
        drawer.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(drawer, -1, -1)
        drawer.post { drawer.translationY = drawer.height.toFloat() }
    }

    private fun openDrawer() {
        drawer.animate().translationY(0f).setDuration(380).setInterpolator(DecelerateInterpolator(2f)).start()
    }
    private fun closeDrawer() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(search.windowToken, 0)
        search.setText("")
        drawer.animate().translationY(drawer.height.toFloat()).setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    // ---------- actions ----------
    private fun quickAction(n: String) = when (n) {
        "Camera" -> safeStart(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        "Photos" -> safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
        "Clock" -> safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        "Settings" -> safeStart(Intent(Settings.ACTION_SETTINGS))
        else -> toggleTorch()
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return toast("This phone has no torch")
            torchOn = !torchOn; cm.setTorchMode(id, torchOn)
        } catch (e: Exception) { toast("Torch is not available") }
    }

    private fun safeStart(i: Intent) = try { startActivity(i) } catch (e: Exception) { toast("Cannot open this on your phone") }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun showMenu() {
        AlertDialog.Builder(this).setItems(arrayOf("Change wallpaper", "Icon size", "Default launcher settings")) { _, w ->
            when (w) { 0 -> pickWallpaper(); 1 -> iconSizeDialog(); else -> safeStart(Intent(Settings.ACTION_HOME_SETTINGS)) }
        }.show()
    }

    private fun iconSizeDialog() {
        val sb = SeekBar(this).apply { max = 40; progress = iconDp - 40; setPadding(px(24), px(24), px(24), px(8)) }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, u: Boolean) {
                iconDp = 40 + v
                root.removeAllViews(); buildHome(); buildDrawer()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        AlertDialog.Builder(this).setTitle("Icon size").setView(sb).setPositiveButton("Done", null).show()
    }

    // ---------- wallpaper (works with any gallery photo) ----------
    private fun pickWallpaper() {
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(Intent.createChooser(i, "Choose wallpaper"), REQ_WALL) }
        catch (e: Exception) { toast("No gallery app found") }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (req != REQ_WALL || res != RESULT_OK || uri == null) return
        toast("Setting wallpaper…")
        thread {
            try {
                val bmp = decode(uri)
                WallpaperManager.getInstance(this).setBitmap(bmp)
                runOnUiThread { toast("Wallpaper updated") }
            } catch (e: Throwable) { runOnUiThread { toast("Could not set this photo") } }
        }
    }

    /** Decodes with down-sampling so large camera photos never crash the app. */
    private fun decode(uri: Uri): Bitmap {
        val m = resources.displayMetrics
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var s = 1
        while (bounds.outWidth / (s * 2) >= m.widthPixels * 1.5 && bounds.outHeight / (s * 2) >= m.heightPixels * 1.5) s *= 2
        val o = BitmapFactory.Options().apply { inSampleSize = s }
        return contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
    }
}
