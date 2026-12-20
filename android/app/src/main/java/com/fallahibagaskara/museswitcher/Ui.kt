package com.fallahibagaskara.museswitcher

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Programmatic Views UI — no XML layouts, so there are no resource
 * references to get wrong, and dark mode is one palette switch. Visual
 * language follows the iOS redesign: cards, coloured initial avatars,
 * green/orange/red quota bars.
 */
class Ui(val activity: Activity) {
    // Tim Don Cobra: always the light "blog" look (www.doncobra.com) —
    // cream grid wall, black ink outlines, hard offset shadows, marker colours.
    val dark: Boolean = false

    val bg = Color.parseColor("#F2FBFB")
    val card = Color.WHITE
    val text = Color.parseColor("#000000")
    val muted = Color.parseColor("#4A4A55")
    val line = Color.parseColor("#000000")
    val ink = Color.parseColor("#000000")
    val accent = Color.parseColor("#8B5CF6")
    val teal = Color.parseColor("#0E9F94")
    val coral = Color.parseColor("#FF8A7A")
    val sun = Color.parseColor("#FFD23F")
    val pink = Color.parseColor("#FFE2E2")
    val yellow = Color.parseColor("#FFF1BF")
    val lilac = Color.parseColor("#E6E1FF")
    val mint = Color.parseColor("#D8F5EF")
    val danger = Color.parseColor("#DC2626")
    val warn = Color.parseColor("#F59E0B")

    // Hero = the blog ticker gradient: teal -> purple.
    val heroStart = teal
    val heroEnd = accent
    val indigo = accent

    /** Handwriting font of the blog (Architects Daughter, SIL OFL). */
    val hand: Typeface = try {
        Typeface.createFromAsset(activity.assets, "fonts/ArchitectsDaughter-Regular.ttf")
    } catch (e: Exception) { Typeface.DEFAULT_BOLD }

    /** Fill + 2.5dp black outline + hard black offset shadow (blog .card / .btn). */
    fun brut(fill: Int, radiusDp: Int = 16, shadowDp: Int = 4): Drawable = object : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            val sh = dp(shadowDp).toFloat(); val r = dp(radiusDp).toFloat()
            val sw = dp(2).toFloat() + dp(1) / 2f
            p.style = Paint.Style.FILL; p.color = ink
            canvas.drawRoundRect(RectF(b.left + sh, b.top + sh, b.right.toFloat(), b.bottom.toFloat()), r, r, p)
            val face = RectF(b.left + sw / 2, b.top + sw / 2, b.right - sh - sw / 2, b.bottom - sh - sw / 2)
            p.color = fill
            canvas.drawRoundRect(face, r, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.color = ink
            canvas.drawRoundRect(face, r, r, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Page wall: cream with faint 32dp grid, like the blog background. */
    fun wall(): Drawable = object : Drawable() {
        private val p = Paint().apply { color = Color.argb(15, 17, 17, 17); strokeWidth = 1f }
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawColor(bg)
            val step = dp(32).toFloat()
            var x = b.left.toFloat(); while (x < b.right) { canvas.drawLine(x, b.top.toFloat(), x, b.bottom.toFloat(), p); x += step }
            var y = b.top.toFloat(); while (y < b.bottom) { canvas.drawLine(b.left.toFloat(), y, b.right.toFloat(), y, p); y += step }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    /** Quota color by how much is LEFT (iOS AppTheme.quotaColor): red <= 10, orange <= 30, else green. */
    fun quotaColor(remainingPercent: Int): Int = when {
        remainingPercent <= 10 -> Color.parseColor("#EF4444")
        remainingPercent <= 30 -> Color.parseColor("#F59E0B")
        else -> Color.parseColor("#22C55E")
    }

    /** "5 min ago", "2 hr ago", "yesterday" — Android mirror of iOS
     *  AppTheme.relativeText (RelativeDateTimeFormatter, short style). */
    fun relativeTime(millis: Long): String {
        val diff = System.currentTimeMillis() - millis
        if (diff < 60_000) return L("just now", "baru saja", "刚刚")
        val min = diff / 60_000
        if (min < 60) return L("$min min ago", "$min mnt lalu", "$min 分钟前")
        val hr = min / 60
        if (hr < 24) return L("$hr hr ago", "$hr jam lalu", "$hr 小时前")
        val days = hr / 24
        if (days == 1L) return L("yesterday", "kemarin", "昨天")
        return L("$days days ago", "$days hari lalu", "$days 天前")
    }

    fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

    fun rounded(fill: Int, radiusDp: Int = 16, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(2), stroke)
        }

    fun column(vararg children: View): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        children.forEach { addView(it) }
    }

    fun row(vararg children: View): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        children.forEach { addView(it) }
    }

    fun lp(
        width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
        height: Int = ViewGroup.LayoutParams.WRAP_CONTENT,
        weight: Float = 0f, top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0
    ): LinearLayout.LayoutParams = LinearLayout.LayoutParams(width, height, weight).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
        marginStart = dp(start); marginEnd = dp(end)
    }

    val wrap: Int get() = ViewGroup.LayoutParams.WRAP_CONTENT
    val match: Int get() = ViewGroup.LayoutParams.MATCH_PARENT

    fun title(s: String, size: Float = 24f): TextView = TextView(activity).apply {
        text = s; textSize = size * textScale; setTextColor(this@Ui.text)
        typeface = hand
    }

    /** Handwriting reads smaller than system text, so every label is scaled up a bit. */
    val textScale = 1.15f

    fun label(s: String, size: Float = 15f, color: Int = text, bold: Boolean = false): TextView =
        TextView(activity).apply {
            textSize = size * textScale; setTextColor(color)
            typeface = hand
            if (bold) paint.isFakeBoldText = true
            setLineSpacing(dp(2).toFloat(), 1.2f)
            collapsible(this, s)
        }

    /**
     * Long help text starts folded (first ~160 chars) with a
     * "Read more" link; a tap toggles the full text.
     */
    fun collapsible(tv: TextView, full: String, limit: Int = 220) {
        if (full.length <= limit) { tv.text = full; return }
        var cut = full.lastIndexOf(' ', 160).let { if (it < 80) 160 else it }
        val more = L(" Read more ▾", " Baca selengkapnya ▾", " 展开 ▾")
        val less = L(" Close ▴", " Tutup ▴", " 收起 ▴")
        fun styled(body: String, tail: String): CharSequence =
            android.text.SpannableStringBuilder(body).apply {
                val st = length; append(tail)
                setSpan(android.text.style.ForegroundColorSpan(accent), st, length, 0)
                setSpan(android.text.style.UnderlineSpan(), st, length, 0)
            }
        val folded = styled(full.substring(0, cut).trimEnd() + "…", more)
        val open = styled(full, less)
        var expanded = false
        tv.text = folded
        tv.isClickable = true
        tv.setOnClickListener {
            expanded = !expanded
            tv.text = if (expanded) open else folded
        }
    }

    fun mutedLabel(s: String, size: Float = 13f): TextView = label(s, size, muted)

    fun cardView(content: View, onClick: (() -> Unit)? = null): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = brut(card, 16, 5)
            setPadding(dp(16), dp(14), dp(16 + 5), dp(14 + 5))
            addView(content)
            if (onClick != null) { isClickable = true; setOnClickListener { onClick() } }
        }

    fun button(s: String, primary: Boolean = false, dangerBtn: Boolean = false, onClick: () -> Unit): Button =
        Button(activity).apply {
            text = s; isAllCaps = false; textSize = 15f * textScale
            typeface = hand
            stateListAnimator = null
            when {
                primary -> { background = brut(accent, 12, 4); setTextColor(Color.WHITE) }
                dangerBtn -> { background = brut(pink, 12, 4); setTextColor(danger) }
                else -> { background = brut(card, 12, 4); setTextColor(this@Ui.text) }
            }
            setPadding(dp(14), dp(8), dp(14 + 4), dp(8 + 4))
            minHeight = dp(44); minimumHeight = dp(44)
            minWidth = 0; minimumWidth = 0
            setOnClickListener { onClick() }
        }

    /** Square 46dp button for one glyph (back, attach, @, send, more). */
    fun iconButton(glyph: String, fill: Int = card, glyphColor: Int = text, onClick: () -> Unit): Button =
        Button(activity).apply {
            text = glyph; isAllCaps = false; textSize = 18f
            stateListAnimator = null
            background = brut(fill, 12, 3)
            setTextColor(glyphColor)
            setPadding(0, 0, dp(3), dp(3))
            minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            setOnClickListener { onClick() }
        }

    fun chip(s: String, selected: Boolean, onClick: () -> Unit): Button = Button(activity).apply {
        text = s; isAllCaps = false; textSize = 13f; typeface = hand
        stateListAnimator = null
        background = if (selected) brut(accent, 20, 3) else brut(card, 20, 3)
        setTextColor(if (selected) Color.WHITE else this@Ui.text)
        setPadding(dp(12), dp(4), dp(12 + 3), dp(4 + 3))
        minHeight = dp(40); minimumHeight = dp(40)
        minWidth = 0; minimumWidth = 0
        setOnClickListener { onClick() }
    }

    fun input(hintText: String, value: String = "", multiline: Boolean = false, minLines: Int = 1): EditText =
        EditText(activity).apply {
            hint = hintText; setText(value)
            textSize = 16f * textScale; setTextColor(this@Ui.text); setHintTextColor(muted)
            typeface = hand
            background = brut(card, 12, 3)
            setPadding(dp(14), dp(12), dp(14 + 3), dp(12 + 3))
            if (multiline) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                gravity = Gravity.TOP or Gravity.START
                this.minLines = minLines
            } else {
                inputType = InputType.TYPE_CLASS_TEXT
                isSingleLine = true
            }
        }

    /** Password field: masked, no suggestions/autocorrect. */
    fun passwordInput(hintText: String): EditText = input(hintText).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    /** Small capsule badge, like the iOS proxy badge on account cards. */
    fun badge(s: String, active: Boolean): TextView = TextView(activity).apply {
        text = s; textSize = 12f
        typeface = hand
        setTextColor(Color.BLACK)
        background = rounded(if (active) mint else Color.WHITE, 12, ink)
        setPadding(dp(8), dp(3), dp(8), dp(3))
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    fun check(s: String, checked: Boolean): CheckBox = CheckBox(activity).apply {
        text = s; isChecked = checked; textSize = 15f; setTextColor(this@Ui.text); typeface = hand
        buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        minHeight = dp(44)
    }

    fun avatar(name: String, colorHex: String, sizeDp: Int = 44): TextView = TextView(activity).apply {
        text = name.trim().take(1).uppercase().ifEmpty { "?" }
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = sizeDp * 0.42f
        typeface = hand
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(try { Color.parseColor(colorHex) } catch (e: Exception) { accent })
            setStroke(dp(2), ink)
        }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    /** Member photo avatar (oval-cropped), or the initial fallback. */
    fun avatarPhoto(
        name: String, colorHex: String, photo: java.io.File?, sizeDp: Int = 44
    ): View {
        if (photo == null || !photo.exists()) return avatar(name, colorHex, sizeDp)
        val bitmap = try {
            android.graphics.BitmapFactory.decodeFile(photo.absolutePath)
        } catch (e: Exception) { null }
        if (bitmap == null) return avatar(name, colorHex, sizeDp)
        return android.widget.ImageView(activity).apply {
            setImageBitmap(bitmap)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
            contentDescription = name
        }
    }

    fun spacer(h: Int): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(match, dp(h))
    }

    fun scroll(content: View): ScrollView = ScrollView(activity).apply {
        background = wall()
        isFillViewport = true
        addView(content)
    }

    fun page(vararg children: View): ScrollView {
        val col = column(*children)
        col.setPadding(dp(18), dp(18), dp(18), dp(32))
        return scroll(col)
    }

    /** Quota bar: remaining percent, filled with what is LEFT, colored
     *  like iOS (green > 30, orange > 10, red below). */
    fun quotaBar(remainingPercent: Int): View = object : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val r = height / 2f
            paint.color = Color.parseColor("#E6E6E6")
            canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, paint)
            val pct = remainingPercent.coerceIn(0, 100)
            if (pct == 0) return
            paint.color = quotaColor(pct)
            val w = maxOf(height.toFloat(), width * pct / 100f)
            canvas.drawRoundRect(RectF(0f, 0f, w, height.toFloat()), r, r, paint)
        }
    }.apply { layoutParams = LinearLayout.LayoutParams(match, dp(10)) }

    /**
     * The iOS hero gradient (indigo -> blue, diagonal) with the two
     * translucent white circles iOS overlays at the top-right and
     * bottom-right corners. A custom Drawable, not a plain
     * GradientDrawable, because programmatic Views has no built-in way
     * to layer circles over a gradient.
     */
    fun heroDrawable(): Drawable = object : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            val sh = dp(6).toFloat(); val r = dp(18).toFloat(); val sw = dp(3).toFloat()
            paint.style = Paint.Style.FILL; paint.shader = null; paint.color = ink
            canvas.drawRoundRect(RectF(b.left + sh, b.top + sh, b.right.toFloat(), b.bottom.toFloat()), r, r, paint)
            val face = RectF(b.left + sw / 2, b.top + sw / 2, b.right - sh - sw / 2, b.bottom - sh - sw / 2)
            paint.shader = LinearGradient(face.left, face.top, face.right, face.bottom, heroStart, heroEnd, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(face, r, r, paint)
            paint.shader = null
            paint.color = Color.argb(40, 255, 210, 63)
            canvas.drawCircle(face.right - dp(30), face.top + dp(10), dp(70).toFloat(), paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = sw; paint.color = ink
            canvas.drawRoundRect(face, r, r, paint)
            paint.style = Paint.Style.FILL
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** White label for use on the hero gradient (alpha 217 = iOS white 85%). */
    fun whiteLabel(s: String, size: Float = 15f, alpha: Int = 255, bold: Boolean = false): TextView =
        TextView(activity).apply {
            text = s; textSize = size
            setTextColor(Color.argb(alpha, 255, 255, 255))
            typeface = hand
            setLineSpacing(0f, 1.15f)
        }

    /** White capsule button with indigo text — the "Open" pill on the iOS summary card. */
    fun whitePillButton(s: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = s; textSize = 15f; gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
        typeface = hand
        background = brut(sun, 20, 3)
        setPadding(dp(14), dp(7), dp(14 + 3), dp(7 + 3))
        isClickable = true; setOnClickListener { onClick() }
    }

    /** Translucent-white capsule with white text — the "↻ Quota" pill on the iOS summary card. */
    fun ghostPillButton(s: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = s; textSize = 12f; gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        typeface = hand
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(Color.argb(51, 255, 255, 255))
            cornerRadius = dp(20).toFloat()
        }
        setPadding(dp(12), dp(7), dp(12), dp(7))
        isClickable = true; setOnClickListener { onClick() }
    }

    /** Translucent-white circle icon, like the bolt badge on the iOS summary card. */
    fun ghostCircle(glyph: String, sizeDp: Int = 36, glyphSize: Float = 16f): TextView = TextView(activity).apply {
        text = glyph; gravity = Gravity.CENTER
        setTextColor(Color.WHITE); textSize = glyphSize
        typeface = hand
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(51, 255, 255, 255))
        }
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

    /** Square tile with the hero gradient — the Group Chats icon on iOS (52dp, 15dp radius). */
    fun gradientTile(glyph: String, sizeDp: Int = 52, glyphSize: Float = 22f, radiusDp: Int = 15, fill: Int = lilac): TextView =
        TextView(activity).apply {
            text = glyph; gravity = Gravity.CENTER
            setTextColor(Color.BLACK); textSize = glyphSize
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(fill)
                cornerRadius = dp(radiusDp).toFloat()
                setStroke(dp(2), ink)
            }
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    /** Square tile with one solid color, like the tinted icons on the iOS backup rows. */
    fun colorTile(glyph: String, colorHex: String, sizeDp: Int = 36, glyphSize: Float = 18f, radiusDp: Int = 9): TextView =
        TextView(activity).apply {
            text = glyph; gravity = Gravity.CENTER
            setTextColor(Color.BLACK); textSize = glyphSize
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(try { Color.parseColor(colorHex) } catch (e: Exception) { accent })
                cornerRadius = dp(radiusDp).toFloat()
                setStroke(dp(2), ink)
            }
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    /** Small grey capsule with the count in it, like the "Accounts (N)" badge on iOS. */
    fun countPill(s: String): TextView = TextView(activity).apply {
        text = s; textSize = 12f; gravity = Gravity.CENTER
        setTextColor(Color.BLACK)
        typeface = hand
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(yellow)
            setStroke(dp(2), ink)
            cornerRadius = dp(12).toFloat()
        }
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    /** Borderless accent text button, like iOS "Manage". */
    fun textButton(s: String, onClick: () -> Unit): TextView = TextView(activity).apply {
        text = s; textSize = 15f
        setTextColor(accent)
        typeface = hand
        setPadding(dp(8), dp(10), dp(8), dp(10))
        minHeight = dp(44); gravity = Gravity.CENTER_VERTICAL
        isClickable = true; setOnClickListener { onClick() }
    }

    fun hairline(color: Int): View = View(activity).apply {
        setBackgroundColor(color)
        layoutParams = LinearLayout.LayoutParams(match, dp(1))
    }

    /** The white 25% divider inside the hero card on iOS. */
    fun dividerWhite(): View = hairline(Color.argb(64, 255, 255, 255))

    /** Hero-gradient card (iOS summary card): 20dp padding, no stroke. */
    fun heroCard(content: View): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = heroDrawable()
        setPadding(dp(20), dp(20), dp(20 + 6), dp(20 + 6))
        addView(content)
    }
}
