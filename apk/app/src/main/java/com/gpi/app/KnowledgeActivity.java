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
        setupShell("Knowledge Center", NAV_NONE);
        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);
        search = Ui.search(this, "Ask or search: e.g. resistance, traps, silkworm hygiene");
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
        reload();
    }

    private void reload() {
        list.removeAllViews();
        Db db = Db.get(this);
        String q = Db.ftsQuery(search.getText().toString());
        List<Row> docs = q == null
                ? db.rows("SELECT id, title, category, body, source FROM knowledge_docs ORDER BY category, title")
                : db.rows("SELECT d.id, d.title, d.category, d.body, d.source, snippet(knowledge_fts, '[', ']', '…', -1, 18) snip FROM knowledge_fts JOIN knowledge_docs d ON d.id=knowledge_fts.docid WHERE knowledge_fts MATCH ? ORDER BY d.title", q);
        LinearLayout c = Ui.card(this, list);
        c.addView(Ui.text(this, "📖 Documents (" + docs.size() + ")", 16, Ui.TEXT, true));
        for (Row d : docs) {
            c.addView(Ui.row(this, null, d.s("title"), d.has("snip") ? d.s("snip") : d.s("category"), "›", v -> Ui.info(this, d.s("title"), d.s("body") + "\n\nSource: " + d.s("source"))));
        }
        if (q != null) {
            List<Row> pests = db.rows("SELECT p.id, p.scientific_name, p.category, snippet(pest_fts, '[', ']', '…', -1, 14) snip FROM pest_fts JOIN pests p ON p.id=pest_fts.docid WHERE pest_fts MATCH ? LIMIT 20", q);
            LinearLayout pc = Ui.card(this, list);
            pc.addView(Ui.text(this, "🐛 Encyclopedia matches (" + pests.size() + ")", 16, Ui.TEXT, true));
            for (Row p : pests) {
                final long id = p.l("id");
                pc.addView(Ui.row(this, Pickers.catEmoji(p.s("category")), p.s("scientific_name"), p.s("snip"), "›", v -> {
                    Intent in = new Intent(this, PestDetailActivity.class);
                    in.putExtra("id", id);
                    startActivity(in);
                }));
            }
        }
        LinearLayout n = Ui.card(this, list);
        n.addView(Ui.muted(this, "Answers come only from documents stored on this device, with their sources. GPI does not generate scientific references or pesticide instructions."));
    }
}
