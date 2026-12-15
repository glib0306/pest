package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;

/** Knowledge Center (SRS 4.7, DEC-22): local FTS4 retrieval over indexed documents and the encyclopedia. No language model. */
public class KnowledgeActivity extends BaseActivity {
    private EditText search;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Library", NAV_NONE);   // same name as its tile
        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);
        search = Ui.search(this, "Search, e.g. resistance or traps");
        root.addView(search);
        ScrollView sv = new ScrollView(this);
        list = Ui.v(this);
        list.setPadding(0, 0, 0, dp(14));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        content.addView(root);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) { reload(); }
        });
    }

    static final int REQ_IMPORT = 51;

    @Override
    protected void onResume() {
        super.onResume();
        reload();
    }

    /** PDF documents and videos in GPI/Learning, with the progress reached (EDU-002/003/007/010). */
    private void learningCard() {
        java.util.List<java.io.File> fs = LearnActivity.files(this);
        LinearLayout c = Ui.card(this, list);
        int done = 0;
        for (java.io.File f : fs) if (LearnActivity.progress(this, f.getName()) >= 1) done++;
        c.addView(Ui.text(this, "🎓 Learning materials", 16, Ui.TEXT, true));
        if (fs.isEmpty()) c.addView(Ui.muted(this, "Your own training PDFs and videos (MP4, 3GP, WebM, MKV), opened offline. Import them here or copy them over USB to Android/data/com.gpi.app/files/GPI/Learning."));
        else c.addView(Ui.muted(this, done + " of " + fs.size() + " completed"));
        for (java.io.File f : fs) {
            double p = LearnActivity.progress(this, f.getName());
            String state = p >= 1 ? "✅ Completed" : p > 0 ? "▶ " + Math.round(p * 100) + "%" : com.gpi.app.core.I18n.tr(this, "Not started");
            String kind = LearnActivity.isPdf(f.getName()) ? "PDF" : com.gpi.app.core.I18n.tr(this, "Video");
            c.addView(Ui.row(this, LearnActivity.isPdf(f.getName()) ? "📄" : "🎬", f.getName(), kind + " · " + (f.length() / 1024 / 1024 > 0 ? f.length() / 1024 / 1024 + " MB" : f.length() / 1024 + " KB") + " · " + state, "›", v -> {
                Intent in = new Intent(this, LearnActivity.class);
                in.putExtra("name", f.getName());
                startActivity(in);
            }));
        }
        c.addView(Ui.button(this, "➕  Import PDF or video", false, v -> {
            Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            in.addCategory(Intent.CATEGORY_OPENABLE);
            in.setType("*/*");
            in.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "video/*"});
            try { startActivityForResult(in, REQ_IMPORT); } catch (Exception e) { Ui.toast(this, "No file picker on this phone. Copy the files over USB instead."); }
        }));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri uri = data.getData();
        String name = null;
        try (android.database.Cursor cur = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Exception ignored) {}
        if (name == null) name = "learning_" + System.currentTimeMillis() + ".pdf";
        name = new java.io.File(name).getName().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!LearnActivity.isPdf(name) && !LearnActivity.isVideo(name)) { Ui.toast(this, "Only PDF and video files (MP4, 3GP, WebM, MKV) can be added."); return; }
        java.io.File dst = new java.io.File(LearnActivity.folder(this), name);
        try (java.io.InputStream in = getContentResolver().openInputStream(uri); java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            Db.get(this).audit("learn_import", name);
            Ui.toast(this, "Added to Learning materials");
        } catch (Exception e) {
            dst.delete();
            Ui.toast(this, "Could not copy the file.");
        }
        reload();
    }

    private void reload() {
        list.removeAllViews();
        Db db = Db.get(this);
        String q = Db.ftsQuery(search.getText().toString());
        List<Row> docs = q == null
                ? db.rows("SELECT id, title, category, body, source FROM knowledge_docs ORDER BY category='Guide' DESC, category, title")   // how GPI works first
                : db.rows("SELECT d.id, d.title, d.category, d.body, d.source, snippet(knowledge_fts, '[', ']', '…', -1, 18) snip FROM knowledge_fts JOIN knowledge_docs d ON d.id=knowledge_fts.docid WHERE knowledge_fts MATCH ? ORDER BY d.title", q);
        LinearLayout c = Ui.card(this, list);
        c.addView(Ui.text(this, "📖 Documents (" + docs.size() + ")", 16, Ui.TEXT, true));
        for (Row d : docs) {
            c.addView(Ui.row(this, null, d.s("title"), d.has("snip") ? d.s("snip").replace("[", "").replace("]", "") : d.s("category"), "›", v -> Ui.info(this, d.s("title"), d.s("body") + "\n\nSource: " + Ui.source(d.s("source")))));
        }
        if (q == null) learningCard();   // after the documents: on a new phone it is empty
        if (q != null) {
            List<Row> pests = db.rows("SELECT p.id, p.scientific_name, p.category FROM pest_fts JOIN pests p ON p.id=pest_fts.docid WHERE pest_fts MATCH ? LIMIT 20", q);
            long total = db.num("SELECT COUNT(*) FROM pest_fts WHERE pest_fts MATCH ?", q);
            LinearLayout pc = Ui.card(this, list);
            pc.addView(Ui.text(this, "🐛 Encyclopedia matches (" + total + ")", 16, Ui.TEXT, true));
            final String typed = search.getText().toString().trim();
            for (Row p : pests) {
                final long id = p.l("id");
                pc.addView(Ui.row(this, Pickers.catEmoji(p.s("category")), Pickers.pestLabel(this, id), Pickers.catLabel(p.s("category")), "›", v -> {
                    Intent in = new Intent(this, PestDetailActivity.class);
                    in.putExtra("id", id);
                    startActivity(in);
                }));
            }
            if (total > pests.size()) pc.addView(Ui.button(this, "Show all " + total + " in the Encyclopedia", false, v -> {
                Intent in = new Intent(this, PestListActivity.class);
                in.putExtra("query", typed);
                startActivity(in);
            }));
        }
        LinearLayout n = Ui.card(this, list);
        n.addView(Ui.muted(this, "Answers come only from documents stored on this device, with their sources. GPI does not generate scientific references or pesticide instructions."));
    }
}
