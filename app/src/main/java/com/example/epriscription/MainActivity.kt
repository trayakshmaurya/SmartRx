package com.example.epriscription

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.text.InputType
import android.view.View
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var db: Db
    private var user = listOf<String>() // id, role, name
    private var back: (() -> Unit)? = null
    private var exportFile: File? = null

    override fun onCreate(b: Bundle?) { super.onCreate(b); db = Db(this); login() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { back?.invoke() ?: finish() }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
    private fun screen(heading: String, goBack: (() -> Unit)?, build: LinearLayout.() -> Unit) {
        title = heading; back = goBack
        val box = column().apply(build)
        setContentView(ScrollView(this).apply { addView(box) })
    }
    private fun LinearLayout.button(t: String, f: () -> Unit) = addView(Button(context).apply { text = t; isAllCaps = false; setOnClickListener { f() } })
    private fun LinearLayout.label(t: String) = addView(TextView(context).apply { text = t; textSize = 17f; setPadding(0, 12, 0, 12) })
    private fun LinearLayout.input(h: String, type: Int = InputType.TYPE_CLASS_TEXT) =
        EditText(context).also { it.hint = h; it.inputType = type; addView(it) }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private val secret = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

    private fun login() = screen("Smart E-Prescription", null) {
        val id = input("User ID")
        val pass = input("Password", secret)
        button("Login") {
            val r = db.rows("SELECT id,role,name FROM users WHERE id=? AND pass=?", id.text.toString().trim(), hash(pass.text.toString()))
            if (r.isEmpty()) toast("Wrong ID or password") else { user = r[0]; home() }
        }
        label("Demo: doctor1, patient1, chemist1\nPassword: 1234")
    }

    private fun home() {
        val (id, role, name) = user
        screen("$name ($role)", { login() }) {
            if (role == "doctor") {
                button("Add patient") { addPatient() }
                val q = input("Search patient by ID or name")
                val results = column()
                button("Search") {
                    results.removeAllViews()
                    val s = "%${q.text.toString().trim()}%"
                    val found = db.rows("SELECT id,name,age FROM users WHERE role='patient' AND (id LIKE ? OR name LIKE ?)", s, s)
                    if (found.isEmpty()) results.label("No patient found")
                    found.forEach { p -> results.button("${p[1]} (${p[0]}), age ${p[2]}") { newRx(p) } }
                }
                addView(results)
                label("My prescriptions")
                list("doctor=?", id)
            } else if (role == "patient") {
                label("Patient ID: $id")
                list("patient=?", id)
            } else list("1=1")
            button("Logout") { login() }
        }
    }

    private fun LinearLayout.list(where: String, vararg args: String) {
        val r = db.rows("SELECT id,patient,diagnosis,done FROM rx WHERE $where ORDER BY id DESC", *args)
        if (r.isEmpty()) label("No prescriptions yet")
        r.forEach { x ->
            val status = if (x[3] == "1") "Dispensed" else "Pending"
            button("${date(x[0].toLong())} | ${x[1]} | ${x[2]} | $status") { view(x[0], x[3] == "1") }
        }
    }

    private fun date(t: Long) = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date(t))
    private fun file(id: String) = File(filesDir, "rx_$id.pdf")

    private fun addPatient() = screen("Add patient", { home() }) {
        val id = input("New patient ID (e.g. P002)")
        val name = input("Name")
        val age = input("Age", InputType.TYPE_CLASS_NUMBER)
        val pass = input("Password for patient", secret)
        button("Save") {
            val v = listOf(id, name, age, pass).map { it.text.toString().trim() }
            when {
                v.any { it.isEmpty() } -> toast("Fill all fields")
                db.rows("SELECT id FROM users WHERE id=?", v[0]).isNotEmpty() -> toast("ID already used")
                else -> {
                    db.run("INSERT INTO users VALUES(?,?,?,?,?)", v[0], hash(v[3]), "patient", v[1], v[2])
                    toast("Patient added"); home()
                }
            }
        }
    }

    private fun newRx(p: List<String>) {
        val now = System.currentTimeMillis()
        val pad = Pad(this, 595f, 842f, 90f, 740f, true,
            listOf("Dr: ${user[2]}   ${date(now)}", "Patient: ${p[1]} (${p[0]})   Age: ${p[2]}"))
        val box = column().apply { setPadding(8, 8, 8, 8) }
        val diagnosis = box.input("Diagnosis")
        fun bar(vararg items: Pair<String, (Button) -> Unit>) {
            val row = LinearLayout(this)
            items.forEach { (t, f) ->
                row.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f(this) } },
                    LinearLayout.LayoutParams(0, -2, 1f))
            }
            box.addView(row)
        }
        var c = 0; var s = 0
        bar("Undo" to { _ -> pad.undo() }, "Redo" to { _ -> pad.redo() },
            "Pen" to { b -> pad.eraser = !pad.eraser; b.text = if (pad.eraser) "Eraser" else "Pen" })
        bar("Black" to { b ->
                c = (c + 1) % 3
                pad.color = listOf(Color.BLACK, Color.BLUE, Color.RED)[c]
                b.text = listOf("Black", "Blue", "Red")[c]
            },
            "Thin" to { b ->
                s = (s + 1) % 3
                pad.size = listOf(2f, 3.5f, 5f)[s]
                b.text = listOf("Thin", "Medium", "Thick")[s]
            })
        val info = TextView(this).apply { text = "Page 1 of 1" }
        pad.onPage = { info.text = "Page ${pad.index + 1} of ${pad.pages.size}" }
        box.addView(info)
        box.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))
        bar("< Prev" to { _ -> pad.go(pad.index - 1) }, "Next >" to { _ -> pad.go(pad.index + 1) },
            "Sign & Save" to { _ -> if (pad.isBlank()) toast("Write the prescription first") else sign(pad, p[0], diagnosis.text.toString(), now) })
        title = "New prescription"
        back = { AlertDialog.Builder(this).setMessage("Discard this prescription?")
            .setPositiveButton("Discard") { _, _ -> home() }.setNegativeButton("Keep writing", null).show(); Unit }
        setContentView(box)
    }

    private fun sign(pad: Pad, patient: String, diagnosis: String, now: Long) {
        val sig = Pad(this, 595f, 150f, 0f, 150f, false).apply { size = 4f }
        val frame = FrameLayout(this).apply { addView(sig, -1, resources.displayMetrics.widthPixels / 4) }
        AlertDialog.Builder(this).setTitle("Doctor signature").setView(frame)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                if (sig.isBlank()) toast("Not saved: signature is empty") else {
                    savePdf(pad, sig, file(now.toString()))
                    db.run("INSERT INTO rx(id,patient,doctor,diagnosis) VALUES(?,?,?,?)", now, patient, user[0], diagnosis)
                    toast("Saved and shared with patient and chemist"); home()
                }
            }.show()
    }

    private fun savePdf(pad: Pad, sig: Pad, out: File) {
        val doc = PdfDocument()
        val used = pad.pages.indices.filter { pad.pages[it].strokes.isNotEmpty() }
        used.forEachIndexed { n, i ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n + 1).create())
            val c = page.canvas
            pad.render(c, i)
            c.drawText("Doctor's signature", 360f, 830f, Paint().apply { textSize = 12f })
            c.translate(280f, 743f); c.scale(0.5f, 0.5f)
            sig.render(c, 0)
            doc.finishPage(page)
        }
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun view(id: String, done: Boolean) = screen("Prescription", { home() }) {
        val f = file(id)
        PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            for (i in 0 until pdf.pageCount) pdf.openPage(i).use { page ->
                val bmp = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                addView(ImageView(context).apply { setImageBitmap(bmp); adjustViewBounds = true; setPadding(0, 0, 0, 16) })
            }
        }
        button("Download PDF") {
            exportFile = f
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pdf")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, f.name), 1)
        }
        if (user[1] == "chemist" && !done) button("Mark as dispensed") {
            db.run("UPDATE rx SET done=1 WHERE id=?", id); home()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data ?: return
        val f = exportFile ?: return
        if (req == 1 && res == RESULT_OK) {
            contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
            toast("PDF downloaded")
        }
    }
}
