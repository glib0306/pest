package com.gpi.app;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.gpi.app.core.Crypto;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Lock;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Ui;

/**
 * The app lock screen (DEC-67): the admin PIN before the app is shown again.
 *
 * <p>Wrong attempts are counted and the keypad pauses after five, so the PIN cannot be guessed quickly by someone
 * holding the phone. The pause is kept in memory only: it is a delay, not a security boundary, and the help text
 * on this screen says what the lock does and does not protect.
 */
public class LockActivity extends AppCompatActivity {
    private static final int MAX_TRIES = 5;
    private static final long PAUSE_MS = 30000;
    private static int tries;
    private static long pausedUntil;

    private EditText pin;
    private TextView message;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(I18n.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout body = Ui.v(this);
        body.setPadding(Ui.dp(this, 24), Ui.dp(this, 64), Ui.dp(this, 24), Ui.dp(this, 24));
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        sv.addView(body);
        setContentView(sv);

        body.addView(com.gpi.app.core.Icons.view(this, R.drawable.mi_lock, Ui.GREEN, 56));
        TextView t = Ui.text(this, "GPI is locked", 22, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        body.addView(t);
        TextView s = Ui.muted(this, "Enter the admin PIN to continue.");
        s.setGravity(Gravity.CENTER);
        body.addView(s);

        pin = Ui.edit(this, I18n.tr(this, "PIN"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        body.addView(pin);
        message = Ui.muted(this, "");
        message.setGravity(Gravity.CENTER);
        body.addView(message);
        body.addView(Ui.button(this, "Unlock", true, v -> check()));
        pin.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b2, int c2) {}
            public void onTextChanged(CharSequence c, int a, int b2, int c2) {}
            public void afterTextChanged(Editable e) { if (e.length() >= 4) check(); }
        });

        LinearLayout help = Ui.card(this, body);
        help.addView(Ui.text(this, "What this lock does", 15, Ui.TEXT, true));
        help.addView(Ui.body(this, "It keeps the screens of this app closed until the PIN is entered. It does not encrypt the database on the phone, "
                + "so it does not protect the data from someone who can read the phone's storage. Use the phone's own screen lock for that, and keep backups, "
                + "which carry their own password."));
        help.addView(Ui.muted(this, "There is no way to recover a forgotten PIN. The app can be reinstalled, which deletes its data; a backup can then be restored."));
        show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        show();
    }

    /** The lock screen counts as a screen of the app, so the time away is measured from when it is left too. */
    @Override
    protected void onStart() {
        super.onStart();
        Lock.onStart(this);
    }

    @Override
    protected void onStop() {
        super.onStop();
        Lock.onStop(this);
    }

    /** noHistory finishes this screen when it is left; the next screen to start must be able to ask again. */
    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!isChangingConfigurations()) Lock.cancelled();
    }

    /** Back leaves the app rather than slipping past the lock. */
    @Override
    public void onBackPressed() {
        Lock.cancelled();
        moveTaskToBack(true);
    }

    /** One countdown at a time, however often the screen is shown again during a pause. */
    private final Runnable tick = this::show;

    private void show() {
        long left = pausedUntil - System.currentTimeMillis();
        pin.removeCallbacks(tick);
        String m = "";
        if (left > 0) {
            m = I18n.tr(this, "Too many wrong attempts. Try again in") + " " + ((left + 999) / 1000) + " " + I18n.tr(this, "seconds.");
            pin.setEnabled(false);
            pin.postDelayed(tick, 1000);
        } else {
            pin.setEnabled(true);
            if (tries > 0) m = I18n.tr(this, "Wrong PIN.") + " " + (MAX_TRIES - tries) + " " + I18n.tr(this, "attempts left before a pause.");
        }
        message.setText(m);
    }

    private void check() {
        if (pausedUntil > System.currentTimeMillis()) return;
        String entered = pin.getText().toString().trim();
        if (entered.length() < 4) return;
        if (Crypto.checkPin(entered, Prefs.get(this, "admin_pin", ""))) {
            tries = 0;
            Lock.unlocked();
            Db.get(this).audit("lock.open", "unlocked");
            finish();
            return;
        }
        pin.setText("");
        if (++tries >= MAX_TRIES) {
            tries = 0;
            pausedUntil = System.currentTimeMillis() + PAUSE_MS;
            Db.get(this).audit("lock.fail", MAX_TRIES + " wrong attempts");
        }
        show();
    }
}
