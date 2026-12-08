package com.republiquehagridienne.colibri;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.Toast;

/**
 * Reçoit les demandes « Ajouter à l'écran d'accueil » des autres applications (par exemple un dossier d'un
 * explorateur de fichiers). Le raccourci est enregistré puis placé sur l'accueil par {@link HomeActivity}.
 */
public class PinShortcutActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            ShortcutCompat.Info in = ShortcutCompat.acceptPin(this, getIntent());
            if (in == null) {
                Toast.makeText(this, "Raccourci non pris en charge", Toast.LENGTH_SHORT).show();
            } else {
                Shortcuts store = new Shortcuts(this);
                Shortcuts.Sc sc = store.add(Shortcuts.PIN, in.label, in.pkg + "\n" + in.id);
                Bitmap ic = ShortcutCompat.icon(this, in);
                if (ic != null) store.saveIcon(sc.id, ic);
                store.addPending(sc.id);
                Intent home = new Intent(this, HomeActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(home);
            }
        } catch (RuntimeException ignored) { }
        finish();
    }
}
