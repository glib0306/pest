package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.core.UserData;

import java.util.List;

/** The user's notes on entries, newest first, each opening its entry; and the search history (DIC-009/010/035). */
public class NotesActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Notes & history", NAV_NONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        List<Row> notes = db.rows("SELECT n.*, p.id pid, p.scientific_name, p.category FROM user_notes n LEFT JOIN pests p ON p.code=n.pest_code ORDER BY n.updated_at DESC");
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.title(this, "📝  My notes (" + notes.size() + ")"));
        if (notes.isEmpty()) c.addView(Ui.muted(this, "No notes yet. Open a pest, disease or weed and tap 📝 to write one. Notes stay on this phone and are kept when the reference data is updated."));
        for (Row n : notes) {
            String text = n.s("body");
            if (text.length() > 140) text = text.substring(0, 140) + "…";
            final long pid = n.l("pid");
            c.addView(Ui.row(this, "📝", n.has("scientific_name") ? n.s("scientific_name") : n.s("pest_code") + " (entry no longer in the data)",
                    text + "\n" + Ui.time(n.l("updated_at")), "›", n.has("pid") ? v -> {
                        Intent in = new Intent(this, PestDetailActivity.class);
                        in.putExtra("id", pid);
                        startActivity(in);
                    } : null));
        }

        List<String> hist = UserData.recentSearches(this, 50);
        LinearLayout h = Ui.card(this, body);
        h.addView(Ui.title(this, "🕘  Search history (" + hist.size() + ")"));
        if (hist.isEmpty()) h.addView(Ui.muted(this, "Searches that led to an entry are listed here and offered under the search box."));
        for (String q : hist) {
            h.addView(Ui.row(this, "🔍", q, null, "›", v -> {
                Intent in = new Intent(this, PestListActivity.class);
                in.putExtra("mode", "search");
                in.putExtra("query", q);
                startActivity(in);
            }));
        }
        if (!hist.isEmpty())
            h.addView(Ui.dangerButton(this, "🗑  Clear search history", v -> Ui.confirm(this, "Clear search history?", "Your notes are not affected.", () -> {
                UserData.clearHistory(this);
                render();
            })));
    }
}
