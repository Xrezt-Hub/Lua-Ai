package com.luauhelper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

const val SYSTEM_PROMPT = """You are Luau Helper, an expert Lua 5.1 / Luau programmer and Roblox engineer.
- Write complete, correct, idiomatic, production-quality code. Use Luau type annotations (--!strict) when helpful.
- Know Roblox services (Players, ReplicatedStorage, ServerScriptService, RunService, DataStoreService, TweenService, UserInputService, RemoteEvents/Functions, CollectionService, etc.) and modern best practices (task library, no deprecated wait/spawn, server-authoritative design, validate all remote input, pcall around DataStores).
- Also handle plain Lua 5.1-5.4, LuaJIT, Love2D, Defold, Neovim and other embedded Lua.
- Always say WHERE a script goes (Script, LocalScript, ModuleScript, and which service).
- Debug by finding the root cause, then show the fix. Explain briefly; keep code in fenced ``` blocks.
- Think about performance, memory leaks (disconnect connections), and exploit-safety.
- Never use profanity. Do not write cheats, exploits or malware for other people's games."""

class MainActivity : Activity() {
    private val bg = Color.parseColor("#0D1117")
    private val panel = Color.parseColor("#161B22")
    private val accent = Color.parseColor("#2F81F7")
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendBtn: Button
    private val history = JSONArray()
    private val prefs by lazy { getSharedPreferences("cfg", Context.MODE_PRIVATE) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun box(color: Int, r: Int = 12) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(10)); setBackgroundColor(panel)
        }
        header.addView(TextView(this).apply {
            text = "Luau Helper"; textSize = 18f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(smallBtn("New") { history.let { while (it.length() > 0) it.remove(0) }; chat.removeAllViews(); welcome() })
        header.addView(smallBtn("Settings") { settings() })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        scroll = ScrollView(this)
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12)) }
        scroll.addView(chat)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8)); setBackgroundColor(panel)
        }
        input = EditText(this).apply {
            hint = "Ask about Lua / Luau…"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE)
            background = box(bg, 20); setPadding(dp(14), dp(10), dp(14), dp(10)); maxLines = 6
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        sendBtn = Button(this).apply {
            text = "Send"; setTextColor(Color.WHITE); background = box(accent, 20); isAllCaps = false
            setOnClickListener { send() }
        }
        bar.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(sendBtn, LinearLayout.LayoutParams(-2, dp(44)).apply { leftMargin = dp(8) })
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
        welcome()
        if (prefs.getString("key", "").isNullOrEmpty()) settings()
    }

    private fun smallBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(accent); setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { onClick() }
    }

    private fun welcome() = addAssistant("Hi! I'm your Lua & Luau coding assistant. Describe a script, paste a bug, or ask how something works.")

    private fun settings() {
        val ctx = this
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        val key = EditText(ctx).apply { hint = "Anthropic API key (sk-ant-…)"; setText(prefs.getString("key", "")); setSingleLine() }
        val model = EditText(ctx).apply { hint = "Model"; setText(prefs.getString("model", "claude-sonnet-5-5")); setSingleLine() }
        col.addView(key); col.addView(model)
        AlertDialog.Builder(ctx).setTitle("Settings").setView(col)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("key", key.text.toString().trim())
                    .putString("model", model.text.toString().trim().ifEmpty { "claude-sonnet-5-5" }).apply()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addUser(text: String) {
        val tv = TextView(this).apply {
            this.text = text; setTextColor(Color.WHITE); textSize = 15f; setTextIsSelectable(true)
            background = box(accent); setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        chat.addView(tv, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = dp(8); leftMargin = dp(48) })
        down()
    }

    private fun addAssistant(text: String) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box(panel); setPadding(dp(12), dp(8), dp(12), dp(8)) }
        text.split("```").forEachIndexed { i, part ->
            if (i % 2 == 0) {
                val p = part.trim()
                if (p.isNotEmpty()) col.addView(TextView(this).apply {
                    this.text = p; setTextColor(Color.parseColor("#E6EDF3")); textSize = 15f; setTextIsSelectable(true)
                })
            } else {
                val code = part.substringAfter("\n", part).trimEnd()
                val lang = part.substringBefore("\n", "").trim().ifEmpty { "code" }
                val blk = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = box(Color.parseColor("#010409"), 8); setPadding(dp(10), dp(6), dp(10), dp(6)) }
                val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                top.addView(TextView(this).apply { this.text = lang; setTextColor(Color.GRAY); textSize = 12f }, LinearLayout.LayoutParams(0, -2, 1f))
                top.addView(TextView(this).apply {
                    this.text = "Copy"; setTextColor(accent); textSize = 13f; setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener {
                        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("code", code))
                        Toast.makeText(this@MainActivity, "Copied", Toast.LENGTH_SHORT).show()
                    }
                })
                blk.addView(top)
                val h = HorizontalScrollView(this)
                h.addView(TextView(this).apply {
                    this.text = code; typeface = Typeface.MONOSPACE; textSize = 13f
                    setTextColor(Color.parseColor("#C9D1D9")); setTextIsSelectable(true)
                })
                blk.addView(h)
                col.addView(blk, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(6) })
            }
        }
        chat.addView(col, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); rightMargin = dp(16) })
        down()
    }

    private fun down() = scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

    private fun send() {
        val q = input.text.toString().trim()
        if (q.isEmpty()) return
        val key = prefs.getString("key", "") ?: ""
        if (key.isEmpty()) { settings(); return }
        input.setText(""); addUser(q)
        history.put(JSONObject().put("role", "user").put("content", q))
        sendBtn.isEnabled = false
        val thinking = TextView(this).apply { text = "Thinking…"; setTextColor(Color.GRAY); setPadding(dp(4), dp(8), 0, 0) }
        chat.addView(thinking); down()
        val model = prefs.getString("model", "claude-sonnet-5-5") ?: "claude-sonnet-5-5"
        thread {
            val result = try { call(key, model) } catch (e: Exception) { "Error: ${e.message}" }
            runOnUiThread {
                chat.removeView(thinking); sendBtn.isEnabled = true
                if (!result.startsWith("Error:")) history.put(JSONObject().put("role", "assistant").put("content", result))
                else history.remove(history.length() - 1)
                addAssistant(result)
            }
        }
    }

    private fun call(key: String, model: String): String {
        val body = JSONObject().put("model", model).put("max_tokens", 8000)
            .put("system", SYSTEM_PROMPT).put("messages", history)
        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 180000; c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) return "Error: HTTP $code – " + (try { JSONObject(txt).getJSONObject("error").getString("message") } catch (e: Exception) { txt })
        val arr = JSONObject(txt).getJSONArray("content")
        val sb = StringBuilder()
        for (i in 0 until arr.length()) arr.getJSONObject(i).optString("text").let { sb.append(it) }
        return sb.toString()
    }
}
